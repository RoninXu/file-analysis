package com.ronin.controller;

import com.ronin.model.*;
import com.ronin.service.FileUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/file")
@Tag(name = "文件上传管理", description = "文件上传相关接口")
public class FileUploadController {

    private static final Logger log = LoggerFactory.getLogger(FileUploadController.class);

    @Autowired
    private FileUploadService fileUploadService;

    @PostMapping("/upload/init")
    @Operation(summary = "初始化文件上传", description = "初始化分片上传，返回上传ID")
    public ApiResponse<String> initUpload(
            @Parameter(description = "文件名") @RequestParam String fileName,
            @Parameter(description = "文件大小(字节)") @RequestParam Long fileSize,
            @Parameter(description = "总分片数") @RequestParam Integer totalChunks) {
        
        try {
            // 验证参数
            if (fileName == null || fileName.trim().isEmpty()) {
                return ApiResponse.error("文件名不能为空");
            }
            
            if (fileSize == null || fileSize <= 0) {
                return ApiResponse.error("文件大小必须大于0");
            }
            
            if (totalChunks == null || totalChunks <= 0) {
                return ApiResponse.error("分片数必须大于0");
            }
            
            // 检查文件类型
            if (!isValidFileType(fileName)) {
                return ApiResponse.error("不支持的文件类型，仅支持Excel文件(.xlsx, .xls)");
            }
            
            // 检查文件大小限制 (500MB)
            long maxFileSize = 500 * 1024 * 1024L;
            if (fileSize > maxFileSize) {
                return ApiResponse.error("文件大小超过限制(500MB)");
            }
            
            String uploadId = fileUploadService.initializeUpload(fileName, fileSize, totalChunks);
            log.info("文件上传初始化成功: uploadId={}, fileName={}", uploadId, fileName);
            
            return ApiResponse.success("上传初始化成功", uploadId);
            
        } catch (Exception e) {
            log.error("初始化文件上传失败: fileName={}", fileName, e);
            return ApiResponse.error("初始化上传失败: " + e.getMessage());
        }
    }

    @PostMapping("/upload/chunk")
    @Operation(summary = "上传文件分片", description = "上传单个文件分片")
    public ApiResponse<Boolean> uploadChunk(
            @Parameter(description = "上传ID") @RequestParam String uploadId,
            @Parameter(description = "分片序号(从0开始)") @RequestParam Integer chunkNumber,
            @Parameter(description = "总分片数") @RequestParam Integer totalChunks,
            @Parameter(description = "分片大小") @RequestParam Long chunkSize,
            @Parameter(description = "文件名") @RequestParam String fileName,
            @Parameter(description = "文件哈希(可选)") @RequestParam(required = false) String fileHash,
            @Parameter(description = "分片文件") @RequestParam("chunk") MultipartFile chunk) {
        
        try {
            // 验证参数
            if (uploadId == null || uploadId.trim().isEmpty()) {
                return ApiResponse.error("上传ID不能为空");
            }
            
            if (chunkNumber == null || chunkNumber < 0) {
                return ApiResponse.error("分片序号无效");
            }
            
            if (chunk == null || chunk.isEmpty()) {
                return ApiResponse.error("分片文件不能为空");
            }
            
            if (chunkNumber >= totalChunks) {
                return ApiResponse.error("分片序号超出范围");
            }
            
            // 构建上传请求
            ChunkUploadRequest request = new ChunkUploadRequest();
            request.setUploadId(uploadId);
            request.setChunkNumber(chunkNumber);
            request.setTotalChunks(totalChunks);
            request.setChunkSize(chunkSize);
            request.setFileName(fileName);
            request.setFileHash(fileHash);
            request.setChunk(chunk);
            
            boolean success = fileUploadService.handleChunkUpload(request);
            
            if (success) {
                log.debug("分片上传成功: uploadId={}, chunkNumber={}", uploadId, chunkNumber);
                return ApiResponse.success("分片上传成功", true);
            } else {
                log.error("分片上传失败: uploadId={}, chunkNumber={}", uploadId, chunkNumber);
                return ApiResponse.error("分片上传失败");
            }
            
        } catch (Exception e) {
            log.error("上传分片异常: uploadId={}, chunkNumber={}", uploadId, chunkNumber, e);
            return ApiResponse.error("分片上传异常: " + e.getMessage());
        }
    }

    @GetMapping("/upload/progress/{uploadId}")
    @Operation(summary = "查询上传进度", description = "根据上传ID查询上传进度")
    public ApiResponse<UploadProgress> getUploadProgress(
            @Parameter(description = "上传ID") @PathVariable String uploadId) {
        
        try {
            if (uploadId == null || uploadId.trim().isEmpty()) {
                return ApiResponse.error("上传ID不能为空");
            }
            
            UploadProgress progress = fileUploadService.getUploadProgress(uploadId);
            if (progress == null) {
                return ApiResponse.error("未找到上传记录");
            }
            
            return ApiResponse.success(progress);
            
        } catch (Exception e) {
            log.error("查询上传进度异常: uploadId={}", uploadId, e);
            return ApiResponse.error("查询进度失败: " + e.getMessage());
        }
    }

    @GetMapping("/upload/record/{uploadId}")
    @Operation(summary = "查询上传记录", description = "根据上传ID查询完整的上传记录")
    public ApiResponse<FileUploadRecord> getUploadRecord(
            @Parameter(description = "上传ID") @PathVariable String uploadId) {
        
        try {
            if (uploadId == null || uploadId.trim().isEmpty()) {
                return ApiResponse.error("上传ID不能为空");
            }
            
            FileUploadRecord record = fileUploadService.getFileUploadRecord(uploadId);
            if (record == null) {
                return ApiResponse.error("未找到上传记录");
            }
            
            return ApiResponse.success(record);
            
        } catch (Exception e) {
            log.error("查询上传记录异常: uploadId={}", uploadId, e);
            return ApiResponse.error("查询记录失败: " + e.getMessage());
        }
    }

    @DeleteMapping("/upload/{uploadId}")
    @Operation(summary = "取消上传", description = "取消文件上传并清理相关数据")
    public ApiResponse<Boolean> cancelUpload(
            @Parameter(description = "上传ID") @PathVariable String uploadId) {
        
        try {
            if (uploadId == null || uploadId.trim().isEmpty()) {
                return ApiResponse.error("上传ID不能为空");
            }
            
            // TODO: 实现取消上传逻辑
            // 1. 删除已上传的分片
            // 2. 删除数据库记录
            // 3. 清理Redis缓存
            
            log.info("取消文件上传: uploadId={}", uploadId);
            return ApiResponse.success("上传已取消", true);
            
        } catch (Exception e) {
            log.error("取消上传异常: uploadId={}", uploadId, e);
            return ApiResponse.error("取消上传失败: " + e.getMessage());
        }
    }

    private boolean isValidFileType(String fileName) {
        if (fileName == null) {
            return false;
        }
        
        String lowerCaseFileName = fileName.toLowerCase();
        return lowerCaseFileName.endsWith(".xlsx") || lowerCaseFileName.endsWith(".xls");
    }
}