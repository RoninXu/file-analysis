package com.ronin.consumer;

import com.ronin.model.FileProcessingMessage;
import com.ronin.model.FileUploadRecord;
import com.ronin.service.ExcelParsingService;
import com.ronin.service.FileUploadService;
import com.ronin.service.LoadBalancerService;
import com.ronin.service.InstanceCoordinationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * 文件处理消费者
 * 监听Kafka文件处理队列，执行文件解析任务
 */
@Component
public class FileProcessingConsumer {

    private static final Logger log = LoggerFactory.getLogger(FileProcessingConsumer.class);

    @Autowired
    private FileUploadService fileUploadService;

    @Autowired
    private ExcelParsingService excelParsingService;

    @Autowired
    private LoadBalancerService loadBalancerService;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    /**
     * 处理文件处理消息
     * 支持手动ACK，确保消息处理的可靠性
     */
    @KafkaListener(
        topics = "file-processing-topic",
        groupId = "file-processing-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void processFile(
            @Payload FileProcessingMessage message,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_TIMESTAMP) long timestamp,
            Acknowledgment acknowledgment) {

        String uploadId = message.getUploadId();
        log.info("接收到文件处理消息: uploadId={}, partition={}, priority={}", 
                uploadId, partition, message.getPriority());

        try {
            // 1. 验证消息有效性
            if (!isValidMessage(message)) {
                log.warn("无效的文件处理消息: {}", message);
                acknowledgment.acknowledge();
                return;
            }

            // 2. 负载均衡检查
            String taskType = "file-parsing";
            boolean shouldProcess = loadBalancerService.shouldCurrentInstanceProcess(uploadId, taskType);
            
            if (!shouldProcess) {
                log.info("根据负载均衡策略，当前实例不处理此任务: uploadId={}", uploadId);
                acknowledgment.acknowledge();
                return;
            }

            // 3. 获取文件记录
            FileUploadRecord fileRecord = fileUploadService.getFileUploadRecord(uploadId);
            if (fileRecord == null) {
                log.error("未找到文件上传记录: uploadId={}", uploadId);
                acknowledgment.acknowledge();
                return;
            }

            // 4. 检查文件状态
            if (!FileUploadRecord.UploadStatus.COMPLETED.equals(fileRecord.getStatus())) {
                log.warn("文件状态不正确，跳过处理: uploadId={}, status={}", uploadId, fileRecord.getStatus());
                acknowledgment.acknowledge();
                return;
            }

            // 5. 检查是否已经在处理中
            if (isAlreadyProcessing(uploadId)) {
                log.info("文件已在其他进程中处理: uploadId={}", uploadId);
                acknowledgment.acknowledge();
                return;
            }

            // 6. 执行文件解析
            log.info("开始处理文件: uploadId={}, fileName={}, priority={}", 
                    uploadId, fileRecord.getFileName(), message.getPriority());

            String taskId = excelParsingService.parseExcelFile(fileRecord);
            
            log.info("文件处理任务启动成功: uploadId={}, taskId={}", uploadId, taskId);
            
            // 7. 确认消息
            acknowledgment.acknowledge();

        } catch (Exception e) {
            log.error("处理文件失败: uploadId={}", uploadId, e);
            
            // 对于某些可重试的异常，可以不ACK让消息重新入队
            // 这里简化处理，都进行ACK避免消息堆积
            acknowledgment.acknowledge();
            
            // 记录失败信息，供监控和重试使用
            recordProcessingFailure(uploadId, message, e);
        }
    }

    /**
     * 处理文件处理重试消息
     * 专门用于处理失败重试的任务
     */
    @KafkaListener(
        topics = "file-processing-retry-topic",
        groupId = "file-processing-retry-group"
    )
    public void processFileRetry(
            @Payload FileProcessingMessage message,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            Acknowledgment acknowledgment) {

        String uploadId = message.getUploadId();
        log.info("接收到文件处理重试消息: uploadId={}, partition={}", uploadId, partition);

        try {
            // 重试逻辑相对简单，直接尝试处理
            FileUploadRecord fileRecord = fileUploadService.getFileUploadRecord(uploadId);
            if (fileRecord != null && FileUploadRecord.UploadStatus.COMPLETED.equals(fileRecord.getStatus())) {
                
                if (!isAlreadyProcessing(uploadId)) {
                    String taskId = excelParsingService.parseExcelFile(fileRecord);
                    log.info("文件重试处理成功: uploadId={}, taskId={}", uploadId, taskId);
                } else {
                    log.info("文件已在处理中，跳过重试: uploadId={}", uploadId);
                }
            }

            acknowledgment.acknowledge();

        } catch (Exception e) {
            log.error("文件重试处理失败: uploadId={}", uploadId, e);
            acknowledgment.acknowledge();
        }
    }

    /**
     * 验证消息有效性
     */
    private boolean isValidMessage(FileProcessingMessage message) {
        return message != null 
                && message.getUploadId() != null 
                && !message.getUploadId().trim().isEmpty()
                && message.getFileName() != null
                && message.getS3Key() != null;
    }

    /**
     * 检查文件是否已经在处理中
     */
    private boolean isAlreadyProcessing(String uploadId) {
        try {
            // 这里可以检查Redis或数据库中的处理状态
            // 简化实现，假设通过ExcelParsingService检查
            return false; // 暂时返回false，实际应该实现具体逻辑
        } catch (Exception e) {
            log.warn("检查文件处理状态失败: uploadId={}", uploadId, e);
            return false;
        }
    }

    /**
     * 记录处理失败信息
     */
    private void recordProcessingFailure(String uploadId, FileProcessingMessage message, Exception error) {
        try {
            String currentInstanceId = instanceCoordinationService.getInstanceId();
            log.error("文件处理失败记录: uploadId={}, instanceId={}, error={}", 
                    uploadId, currentInstanceId, error.getMessage());
            
            // 可以发送到死信队列或记录到数据库
            // 这里简化处理，只记录日志
            
        } catch (Exception e) {
            log.error("记录处理失败信息时发生异常: uploadId={}", uploadId, e);
        }
    }
}