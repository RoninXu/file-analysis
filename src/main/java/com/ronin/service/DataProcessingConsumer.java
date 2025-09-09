package com.ronin.service;

import com.ronin.model.DataRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;

@Service
public class DataProcessingConsumer {

    private static final Logger log = LoggerFactory.getLogger(DataProcessingConsumer.class);

    @Autowired
    private DataProcessingService dataProcessingService;

    @Autowired
    private ThreadPoolExecutor processingExecutor;

    @KafkaListener(topics = "data-processing", groupId = "data-processor-group")
    public void processDataRecord(
            @Payload DataRecord record,
            @Header(KafkaHeaders.RECEIVED_PARTITION_ID) int partition,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_TIMESTAMP) long timestamp,
            Acknowledgment acknowledgment) {

        log.debug("收到数据处理消息: businessId={}, partition={}, timestamp={}", 
                 record.getBusinessId(), partition, timestamp);

        try {
            // 异步处理数据记录
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                try {
                    processRecord(record);
                } catch (Exception e) {
                    log.error("处理数据记录失败: businessId={}", record.getBusinessId(), e);
                    handleProcessingError(record, e);
                }
            }, processingExecutor);

            // 等待处理完成后确认消息
            future.whenComplete((result, throwable) -> {
                if (throwable == null) {
                    acknowledgment.acknowledge();
                    log.debug("数据记录处理完成并已确认: businessId={}", record.getBusinessId());
                } else {
                    log.error("数据记录处理异常: businessId={}", record.getBusinessId(), throwable);
                    // 在生产环境中，可能需要实现重试机制或死信队列
                    acknowledgment.acknowledge(); // 暂时还是确认，避免消息重复消费
                }
            });

        } catch (Exception e) {
            log.error("处理Kafka消息时发生异常: businessId={}", record.getBusinessId(), e);
            acknowledgment.acknowledge(); // 确认消息以避免重复消费
        }
    }

    @KafkaListener(topics = "data-retry", groupId = "data-retry-group")
    public void processRetryRecord(
            @Payload DataRecord record,
            @Header(KafkaHeaders.RECEIVED_PARTITION_ID) int partition,
            Acknowledgment acknowledgment) {

        log.info("收到重试数据处理消息: businessId={}, partition={}", record.getBusinessId(), partition);

        try {
            // 处理重试的数据记录
            processRecord(record);
            acknowledgment.acknowledge();
            log.info("重试数据记录处理成功: businessId={}", record.getBusinessId());

        } catch (Exception e) {
            log.error("重试数据记录处理失败: businessId={}", record.getBusinessId(), e);
            handleRetryFailure(record, e);
            acknowledgment.acknowledge();
        }
    }

    @KafkaListener(topics = "task-status-updates", groupId = "task-status-group")
    public void processTaskStatusUpdate(
            @Payload String statusMessage,
            @Header(KafkaHeaders.RECEIVED_PARTITION_ID) int partition,
            Acknowledgment acknowledgment) {

        log.debug("收到任务状态更新消息: partition={}, message={}", partition, statusMessage);

        try {
            // 处理任务状态更新
            handleTaskStatusUpdate(statusMessage);
            acknowledgment.acknowledge();

        } catch (Exception e) {
            log.error("处理任务状态更新失败: message={}", statusMessage, e);
            acknowledgment.acknowledge();
        }
    }

    private void processRecord(DataRecord record) {
        log.debug("开始处理数据记录: businessId={}, type={}", record.getBusinessId(), record.getType());
        
        try {
            // 更新记录状态为处理中
            record.setProcessingStatus(DataRecord.ProcessingStatus.PROCESSING);
            
            // 调用数据处理服务
            dataProcessingService.processDataRecord(record);
            
            // 更新记录状态为成功
            record.setProcessingStatus(DataRecord.ProcessingStatus.SUCCESS);
            
            log.debug("数据记录处理成功: businessId={}", record.getBusinessId());
            
        } catch (Exception e) {
            record.setProcessingStatus(DataRecord.ProcessingStatus.FAILED);
            record.setErrorMessage(e.getMessage());
            log.error("数据记录处理失败: businessId={}", record.getBusinessId(), e);
            throw e;
        }
    }

    private void handleProcessingError(DataRecord record, Exception e) {
        try {
            log.warn("处理数据记录时发生错误，准备发送到错误处理主题: businessId={}", record.getBusinessId());
            
            // 构建错误消息
            String errorMessage = String.format(
                "处理失败: businessId=%s, errorType=%s, errorMessage=%s",
                record.getBusinessId(),
                e.getClass().getSimpleName(),
                e.getMessage()
            );
            
            // 发送到错误处理主题
            dataProcessingService.sendToErrorTopic(record, errorMessage);
            
        } catch (Exception sendError) {
            log.error("发送错误消息到错误处理主题失败: businessId={}", record.getBusinessId(), sendError);
        }
    }

    private void handleRetryFailure(DataRecord record, Exception e) {
        log.error("重试处理最终失败: businessId={}, error={}", record.getBusinessId(), e.getMessage());
        
        // 可以在这里实现最终失败的处理逻辑
        // 例如：发送到死信队列、记录到数据库、发送告警等
        try {
            dataProcessingService.handleFinalFailure(record, e);
        } catch (Exception handleError) {
            log.error("处理最终失败时发生异常: businessId={}", record.getBusinessId(), handleError);
        }
    }

    private void handleTaskStatusUpdate(String statusMessage) {
        // 解析状态消息并更新相关任务状态
        // 这里可以根据具体的消息格式进行解析和处理
        log.debug("处理任务状态更新: {}", statusMessage);
        
        try {
            dataProcessingService.updateTaskStatus(statusMessage);
        } catch (Exception e) {
            log.error("更新任务状态失败: message={}", statusMessage, e);
            throw e;
        }
    }
}