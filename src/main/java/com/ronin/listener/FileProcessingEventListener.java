package com.ronin.listener;

import com.ronin.event.FileUploadCompletedEvent;
import com.ronin.service.ExcelParsingService;
import com.ronin.service.LoadBalancerService;
import com.ronin.service.InstanceCoordinationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 文件处理事件监听器
 * 监听文件上传完成事件，自动触发解析任务
 */
@Component
public class FileProcessingEventListener {

    private static final Logger log = LoggerFactory.getLogger(FileProcessingEventListener.class);

    @Autowired
    private ExcelParsingService excelParsingService;

    @Autowired
    private LoadBalancerService loadBalancerService;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    /**
     * 处理文件上传完成事件
     * 使用@Async注解确保异步处理，不阻塞文件上传的响应
     */
    @EventListener
    @Async("processingExecutor") // 使用专门的线程池
    public void handleFileUploadCompleted(FileUploadCompletedEvent event) {
        String uploadId = event.getUploadId();
        
        try {
            log.info("接收到文件上传完成事件: uploadId={}, fileName={}", 
                    uploadId, event.getFileRecord().getFileName());

            // 检查当前实例是否应该处理这个任务（负载均衡）
            String taskType = "file-parsing";
            boolean shouldProcess = loadBalancerService.shouldCurrentInstanceProcess(uploadId, taskType);
            
            if (!shouldProcess) {
                log.info("根据负载均衡策略，当前实例不处理此文件: uploadId={}", uploadId);
                return;
            }

            // 执行文件解析
            log.info("开始执行文件解析任务: uploadId={}", uploadId);
            String taskId = excelParsingService.parseExcelFile(event.getFileRecord());
            
            log.info("文件解析任务启动成功: uploadId={}, taskId={}", uploadId, taskId);

        } catch (Exception e) {
            log.error("处理文件上传完成事件失败: uploadId={}", uploadId, e);
            
            // 记录处理失败，后续可以通过定时任务重试
            recordProcessingFailure(uploadId, e.getMessage());
        }
    }

    /**
     * 记录处理失败信息
     * 用于定时任务重试机制
     */
    private void recordProcessingFailure(String uploadId, String errorMessage) {
        try {
            // 可以记录到数据库或Redis中，供定时任务查询重试
            String failureKey = "processing:failure:" + uploadId;
            String failureInfo = String.format("{\"uploadId\":\"%s\",\"error\":\"%s\",\"timestamp\":%d,\"retryCount\":0}", 
                    uploadId, errorMessage, System.currentTimeMillis());
            
            // 这里可以使用RedisUtil或其他存储方式记录失败信息
            log.warn("记录处理失败信息: uploadId={}, error={}", uploadId, errorMessage);
            
        } catch (Exception e) {
            log.error("记录处理失败信息时发生异常: uploadId={}", uploadId, e);
        }
    }
}