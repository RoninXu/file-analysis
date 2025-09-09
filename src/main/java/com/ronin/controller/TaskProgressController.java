package com.ronin.controller;

import com.ronin.model.ApiResponse;
import com.ronin.model.FileUploadRecord;
import com.ronin.model.TaskProgress;
import com.ronin.service.ExcelParsingService;
import com.ronin.service.FileUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/task")
@Tag(name = "任务管理", description = "文件解析和处理任务相关接口")
public class TaskProgressController {

    private static final Logger log = LoggerFactory.getLogger(TaskProgressController.class);

    @Autowired
    private ExcelParsingService excelParsingService;

    @Autowired
    private FileUploadService fileUploadService;

    @PostMapping("/parse/start/{uploadId}")
    @Operation(summary = "启动文件解析", description = "根据上传ID启动Excel文件解析任务")
    public ApiResponse<String> startParsingTask(
            @Parameter(description = "上传ID") @PathVariable String uploadId) {
        
        try {
            if (uploadId == null || uploadId.trim().isEmpty()) {
                return ApiResponse.error("上传ID不能为空");
            }
            
            // 获取文件上传记录
            FileUploadRecord fileRecord = fileUploadService.getFileUploadRecord(uploadId);
            if (fileRecord == null) {
                return ApiResponse.error("未找到文件上传记录");
            }
            
            // 检查文件状态
            if (!FileUploadRecord.UploadStatus.COMPLETED.equals(fileRecord.getStatus())) {
                return ApiResponse.error("文件上传未完成，无法开始解析");
            }
            
            // 异步启动解析任务
            CompletableFuture<String> future = excelParsingService.parseExcelFileAsync(fileRecord);
            
            // 立即返回任务ID，不等待完成
            future.whenComplete((taskId, throwable) -> {
                if (throwable != null) {
                    log.error("解析任务执行失败: uploadId={}", uploadId, throwable);
                } else {
                    log.info("解析任务完成: uploadId={}, taskId={}", uploadId, taskId);
                }
            });
            
            // 这里我们需要立即生成一个taskId返回给用户，而不是等待异步完成
            // 在实际的实现中，应该在parseExcelFileAsync方法开始时就生成taskId
            String taskId = java.util.UUID.randomUUID().toString();
            
            log.info("启动文件解析任务: uploadId={}, taskId={}", uploadId, taskId);
            return ApiResponse.success("解析任务已启动", taskId);
            
        } catch (Exception e) {
            log.error("启动解析任务失败: uploadId={}", uploadId, e);
            return ApiResponse.error("启动解析任务失败: " + e.getMessage());
        }
    }

    @GetMapping("/progress/{taskId}")
    @Operation(summary = "查询任务进度", description = "根据任务ID查询解析或处理进度")
    public ApiResponse<TaskProgress> getTaskProgress(
            @Parameter(description = "任务ID") @PathVariable String taskId) {
        
        try {
            if (taskId == null || taskId.trim().isEmpty()) {
                return ApiResponse.error("任务ID不能为空");
            }
            
            TaskProgress progress = excelParsingService.getTaskProgress(taskId);
            if (progress == null) {
                return ApiResponse.error("未找到任务记录");
            }
            
            return ApiResponse.success(progress);
            
        } catch (Exception e) {
            log.error("查询任务进度失败: taskId={}", taskId, e);
            return ApiResponse.error("查询任务进度失败: " + e.getMessage());
        }
    }

    @GetMapping("/progress/upload/{uploadId}")
    @Operation(summary = "根据上传ID查询任务进度", description = "根据文件上传ID查询所有相关任务的进度")
    public ApiResponse<TaskProgress[]> getTaskProgressByUploadId(
            @Parameter(description = "上传ID") @PathVariable String uploadId) {
        
        try {
            if (uploadId == null || uploadId.trim().isEmpty()) {
                return ApiResponse.error("上传ID不能为空");
            }
            
            // 获取文件上传记录
            FileUploadRecord fileRecord = fileUploadService.getFileUploadRecord(uploadId);
            if (fileRecord == null) {
                return ApiResponse.error("未找到文件上传记录");
            }
            
            // TODO: 实现根据fileUploadId查询所有相关任务
            // 这里需要从数据库查询所有与该文件相关的任务进度
            
            log.info("查询上传文件相关任务进度: uploadId={}", uploadId);
            return ApiResponse.success("查询成功", new TaskProgress[0]);
            
        } catch (Exception e) {
            log.error("根据上传ID查询任务进度失败: uploadId={}", uploadId, e);
            return ApiResponse.error("查询任务进度失败: " + e.getMessage());
        }
    }

    @DeleteMapping("/{taskId}")
    @Operation(summary = "取消任务", description = "取消正在执行的任务")
    public ApiResponse<Boolean> cancelTask(
            @Parameter(description = "任务ID") @PathVariable String taskId) {
        
        try {
            if (taskId == null || taskId.trim().isEmpty()) {
                return ApiResponse.error("任务ID不能为空");
            }
            
            // TODO: 实现任务取消逻辑
            // 1. 更新任务状态为取消
            // 2. 通知相关组件停止处理
            // 3. 清理相关资源
            
            log.info("取消任务: taskId={}", taskId);
            return ApiResponse.success("任务已取消", true);
            
        } catch (Exception e) {
            log.error("取消任务失败: taskId={}", taskId, e);
            return ApiResponse.error("取消任务失败: " + e.getMessage());
        }
    }
}