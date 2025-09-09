package com.ronin.service;

import com.ronin.event.FileUploadCompletedEvent;
import com.ronin.model.ChunkUploadRequest;
import com.ronin.model.FileUploadRecord;
import com.ronin.model.FileProcessingMessage;
import com.ronin.model.UploadProgress;
import com.ronin.mapper.FileUploadMapper;
import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

@Service
public class FileUploadService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadService.class);
    private static final String UPLOAD_PROGRESS_PREFIX = "upload:progress:";
    private static final String CHUNK_STATUS_PREFIX = "upload:chunks:";

    @Autowired
    private FileUploadMapper fileUploadMapper;

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private S3FileService s3FileService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private KafkaTemplate<String, FileProcessingMessage> kafkaTemplate;

    public String initializeUpload(String fileName, Long fileSize, Integer totalChunks) {
        String uploadId = UUID.randomUUID().toString();
        
        FileUploadRecord record = new FileUploadRecord();
        record.setUploadId(uploadId);
        record.setFileName(fileName);
        record.setFileSize(fileSize);
        record.setStatus(FileUploadRecord.UploadStatus.UPLOADING);
        record.setTotalChunks(totalChunks);
        record.setCompletedChunks(0);
        
        fileUploadMapper.insert(record);
        
        // 初始化Redis中的分片状态
        String chunkKey = CHUNK_STATUS_PREFIX + uploadId;
        for (int i = 0; i < totalChunks; i++) {
            redisUtil.hset(chunkKey, "chunk_" + i, "PENDING");
        }
        redisUtil.hset(chunkKey, "total_chunks", totalChunks.toString());
        redisUtil.hset(chunkKey, "completed_chunks", "0");
        redisUtil.expire(chunkKey, Duration.ofSeconds(24 * 60 * 60)); // 24小时过期
        
        // 初始化进度
        UploadProgress progress = new UploadProgress(0, totalChunks);
        progress.setStatus("UPLOADING");
        progress.setTotalSize(fileSize);
        progress.setUploadedSize(0L);
        updateUploadProgress(uploadId, progress);
        
        log.info("初始化文件上传: uploadId={}, fileName={}, fileSize={}, totalChunks={}", 
                uploadId, fileName, fileSize, totalChunks);
        
        return uploadId;
    }

    public boolean handleChunkUpload(ChunkUploadRequest request) {
        try {
            String uploadId = request.getUploadId();
            Integer chunkNumber = request.getChunkNumber();
            String chunkKey = CHUNK_STATUS_PREFIX + uploadId;
            
            // 检查分片是否已经上传
            String chunkStatus = (String) redisUtil.hget(chunkKey, "chunk_" + chunkNumber);
            if ("COMPLETED".equals(chunkStatus)) {
                log.info("分片已存在，跳过上传: uploadId={}, chunkNumber={}", uploadId, chunkNumber);
                return true;
            }
            
            // 上传分片到S3
            String chunkS3Key = generateChunkS3Key(uploadId, chunkNumber);
            boolean uploadSuccess = s3FileService.uploadChunk(request.getChunk(), chunkS3Key);
            
            if (uploadSuccess) {
                // 更新Redis中的分片状态
                redisUtil.hset(chunkKey, "chunk_" + chunkNumber, "COMPLETED");
                
                // 更新已完成分片数
                String completedCountStr = (String) redisUtil.hget(chunkKey, "completed_chunks");
                int completedCount = Integer.parseInt(completedCountStr) + 1;
                redisUtil.hset(chunkKey, "completed_chunks", String.valueOf(completedCount));
                
                // 更新进度
                updateChunkProgress(uploadId, completedCount, request.getTotalChunks(), request.getChunkSize());
                
                // 检查是否所有分片都已上传完成
                if (completedCount == request.getTotalChunks()) {
                    return mergeFileChunks(uploadId, request.getFileName(), request.getTotalChunks());
                }
                
                log.info("分片上传成功: uploadId={}, chunkNumber={}, progress={}/{}", 
                        uploadId, chunkNumber, completedCount, request.getTotalChunks());
                return true;
            } else {
                log.error("分片上传失败: uploadId={}, chunkNumber={}", uploadId, chunkNumber);
                return false;
            }
        } catch (Exception e) {
            log.error("处理分片上传异常: uploadId={}, chunkNumber={}", 
                     request.getUploadId(), request.getChunkNumber(), e);
            return false;
        }
    }

    private boolean mergeFileChunks(String uploadId, String fileName, Integer totalChunks) {
        try {
            log.info("开始合并文件分片: uploadId={}, totalChunks={}", uploadId, totalChunks);
            
            // 调用S3合并分片
            String finalS3Key = generateFinalS3Key(uploadId, fileName);
            boolean mergeSuccess = s3FileService.mergeChunks(uploadId, totalChunks, finalS3Key);
            
            if (mergeSuccess) {
                // 更新数据库记录
                fileUploadMapper.updateS3Key(uploadId, finalS3Key, FileUploadRecord.UploadStatus.COMPLETED);
                
                // 更新进度为完成
                UploadProgress progress = getUploadProgress(uploadId);
                if (progress != null) {
                    progress.setStatus("COMPLETED");
                    updateUploadProgress(uploadId, progress);
                }
                
                // 获取完整的文件记录
                FileUploadRecord completedRecord = fileUploadMapper.findByUploadId(uploadId);
                
                // 清理Redis中的临时数据
                String chunkKey = CHUNK_STATUS_PREFIX + uploadId;
                redisUtil.del(chunkKey);
                
                log.info("文件合并成功: uploadId={}, s3Key={}", uploadId, finalS3Key);
                
                // 触发文件处理流程
                triggerFileProcessing(uploadId, completedRecord, finalS3Key, fileName, totalChunks);
                
                return true;
            } else {
                // 合并失败，更新状态
                fileUploadMapper.updateProgress(uploadId, FileUploadRecord.UploadStatus.FAILED, totalChunks);
                log.error("文件合并失败: uploadId={}", uploadId);
                return false;
            }
        } catch (Exception e) {
            log.error("合并文件分片异常: uploadId={}", uploadId, e);
            fileUploadMapper.updateProgress(uploadId, FileUploadRecord.UploadStatus.FAILED, totalChunks);
            return false;
        }
    }

    public UploadProgress getUploadProgress(String uploadId) {
        String key = UPLOAD_PROGRESS_PREFIX + uploadId;
        return (UploadProgress) redisUtil.get(key);
    }

    public FileUploadRecord getFileUploadRecord(String uploadId) {
        return fileUploadMapper.findByUploadId(uploadId);
    }

    private void updateUploadProgress(String uploadId, UploadProgress progress) {
        String key = UPLOAD_PROGRESS_PREFIX + uploadId;
        redisUtil.setex(key, progress, 24 * 60 * 60); // 24小时过期
    }

    private void updateChunkProgress(String uploadId, int completedChunks, int totalChunks, Long chunkSize) {
        UploadProgress progress = getUploadProgress(uploadId);
        if (progress != null) {
            progress.setCompletedChunks(completedChunks);
            progress.setUploadedSize(progress.getUploadedSize() + chunkSize);
            updateUploadProgress(uploadId, progress);
        }
        
        // 同步更新数据库
        fileUploadMapper.updateProgress(uploadId, FileUploadRecord.UploadStatus.UPLOADING, completedChunks);
    }

    private String generateChunkS3Key(String uploadId, Integer chunkNumber) {
        return String.format("uploads/chunks/%s/chunk_%d", uploadId, chunkNumber);
    }

    private String generateFinalS3Key(String uploadId, String fileName) {
        return String.format("uploads/files/%s/%s", uploadId, fileName);
    }

    /**
     * 触发文件处理流程
     * 采用多重机制确保处理任务被触发：
     * 1. 发布Spring事件（同步处理）
     * 2. 发送Kafka消息（异步处理）
     */
    private void triggerFileProcessing(String uploadId, FileUploadRecord fileRecord, 
                                     String s3Key, String fileName, Integer totalChunks) {
        try {
            // 1. 发布Spring事件 - 用于同步处理
            if (fileRecord != null) {
                FileUploadCompletedEvent event = new FileUploadCompletedEvent(this, uploadId, fileRecord);
                eventPublisher.publishEvent(event);
                log.info("发布文件上传完成事件: uploadId={}", uploadId);
            }

            // 2. 发送Kafka消息 - 用于异步处理
            FileProcessingMessage message = new FileProcessingMessage(uploadId, fileName, s3Key);
            message.setFileSize(fileRecord != null ? fileRecord.getFileSize() : null);
            message.setTotalChunks(totalChunks);
            
            // 根据文件大小设置优先级
            if (fileRecord != null && fileRecord.getFileSize() != null) {
                if (fileRecord.getFileSize() > 100 * 1024 * 1024) { // 100MB以上为低优先级
                    message.setPriority(8);
                } else if (fileRecord.getFileSize() > 10 * 1024 * 1024) { // 10MB-100MB为中优先级
                    message.setPriority(5);
                } else { // 10MB以下为高优先级
                    message.setPriority(2);
                }
            }

            kafkaTemplate.send("file-processing-topic", uploadId, message);
            log.info("发送文件处理消息到Kafka: uploadId={}, priority={}", uploadId, message.getPriority());

        } catch (Exception e) {
            log.error("触发文件处理流程失败: uploadId={}", uploadId, e);
            // 即使触发失败，也不影响文件上传的成功状态
            // 可以依赖定时任务作为兜底机制
        }
    }
}