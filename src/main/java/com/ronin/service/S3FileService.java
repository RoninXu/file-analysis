package com.ronin.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@Service
public class S3FileService {

    private static final Logger log = LoggerFactory.getLogger(S3FileService.class);

    @Value("${aws.s3.bucket-name}")
    private String bucketName;

    @Value("${aws.s3.region:us-east-1}")
    private String region;

    @Value("${aws.s3.access-key}")
    private String accessKey;

    @Value("${aws.s3.secret-key}")
    private String secretKey;

    private S3Client s3Client;

    @PostConstruct
    public void init() {
        AwsBasicCredentials awsCredentials = AwsBasicCredentials.create(accessKey, secretKey);
        
        this.s3Client = S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(awsCredentials))
                .build();
        
        log.info("S3Client initialized successfully for bucket: {}", bucketName);
    }

    @PreDestroy
    public void cleanup() {
        if (s3Client != null) {
            s3Client.close();
        }
    }

    public boolean uploadChunk(MultipartFile chunk, String s3Key) {
        try (InputStream inputStream = chunk.getInputStream()) {
            PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(s3Key)
                    .contentLength(chunk.getSize())
                    .contentType(chunk.getContentType())
                    .build();

            s3Client.putObject(putObjectRequest, RequestBody.fromInputStream(inputStream, chunk.getSize()));
            
            log.debug("分片上传成功: s3Key={}, size={}", s3Key, chunk.getSize());
            return true;
        } catch (IOException e) {
            log.error("分片上传失败: s3Key={}", s3Key, e);
            return false;
        } catch (S3Exception e) {
            log.error("S3分片上传失败: s3Key={}, errorCode={}", s3Key, e.awsErrorDetails().errorCode(), e);
            return false;
        }
    }

    public boolean mergeChunks(String uploadId, Integer totalChunks, String finalS3Key) {
        try {
            // 创建分段上传
            CreateMultipartUploadRequest createRequest = CreateMultipartUploadRequest.builder()
                    .bucket(bucketName)
                    .key(finalS3Key)
                    .build();

            CreateMultipartUploadResponse createResponse = s3Client.createMultipartUpload(createRequest);
            String uploadIdS3 = createResponse.uploadId();

            List<CompletedPart> completedParts = new ArrayList<>();

            // 复制每个分片到最终文件
            for (int i = 0; i < totalChunks; i++) {
                String chunkS3Key = String.format("uploads/chunks/%s/chunk_%d", uploadId, i);
                
                UploadPartCopyRequest copyRequest = UploadPartCopyRequest.builder()
                        .sourceBucket(bucketName)
                        .sourceKey(chunkS3Key)
                        .destinationBucket(bucketName)
                        .destinationKey(finalS3Key)
                        .uploadId(uploadIdS3)
                        .partNumber(i + 1)
                        .build();

                UploadPartCopyResponse copyResponse = s3Client.uploadPartCopy(copyRequest);
                
                CompletedPart completedPart = CompletedPart.builder()
                        .partNumber(i + 1)
                        .eTag(copyResponse.copyPartResult().eTag())
                        .build();
                        
                completedParts.add(completedPart);
            }

            // 完成分段上传
            CompletedMultipartUpload completedUpload = CompletedMultipartUpload.builder()
                    .parts(completedParts)
                    .build();

            CompleteMultipartUploadRequest completeRequest = CompleteMultipartUploadRequest.builder()
                    .bucket(bucketName)
                    .key(finalS3Key)
                    .uploadId(uploadIdS3)
                    .multipartUpload(completedUpload)
                    .build();

            s3Client.completeMultipartUpload(completeRequest);

            // 删除临时分片文件
            deleteChunks(uploadId, totalChunks);
            
            log.info("文件分片合并成功: uploadId={}, finalS3Key={}, totalChunks={}", uploadId, finalS3Key, totalChunks);
            return true;
            
        } catch (S3Exception e) {
            log.error("S3文件合并失败: uploadId={}, errorCode={}", uploadId, e.awsErrorDetails().errorCode(), e);
            return false;
        } catch (Exception e) {
            log.error("文件合并异常: uploadId={}", uploadId, e);
            return false;
        }
    }

    public InputStream downloadFile(String s3Key) throws IOException {
        try {
            GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(s3Key)
                    .build();

            return s3Client.getObject(getObjectRequest);
        } catch (S3Exception e) {
            log.error("S3文件下载失败: s3Key={}, errorCode={}", s3Key, e.awsErrorDetails().errorCode(), e);
            throw new IOException("文件下载失败: " + e.getMessage(), e);
        }
    }

    public boolean fileExists(String s3Key) {
        try {
            HeadObjectRequest headObjectRequest = HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(s3Key)
                    .build();

            s3Client.headObject(headObjectRequest);
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            log.error("检查S3文件存在性失败: s3Key={}", s3Key, e);
            return false;
        }
    }

    public boolean deleteFile(String s3Key) {
        try {
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(s3Key)
                    .build();

            s3Client.deleteObject(deleteObjectRequest);
            log.info("S3文件删除成功: s3Key={}", s3Key);
            return true;
        } catch (S3Exception e) {
            log.error("S3文件删除失败: s3Key={}, errorCode={}", s3Key, e.awsErrorDetails().errorCode(), e);
            return false;
        }
    }

    private void deleteChunks(String uploadId, Integer totalChunks) {
        for (int i = 0; i < totalChunks; i++) {
            String chunkS3Key = String.format("uploads/chunks/%s/chunk_%d", uploadId, i);
            deleteFile(chunkS3Key);
        }
    }
}