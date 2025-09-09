package com.ronin.service;

import com.ronin.model.DataRecord;
import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DataProcessingService {

    private static final Logger log = LoggerFactory.getLogger(DataProcessingService.class);
    private static final String DEPENDENCY_PREFIX = "dependency:";

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private KafkaTemplate<String, String> stringKafkaTemplate;

    @Autowired
    private KafkaTemplate<String, DataRecord> kafkaTemplate;

    @Autowired
    private DependencyResolver dependencyResolver;

    @Autowired
    private RuleEngineService ruleEngineService;

    @Autowired
    private BatchStorageService batchStorageService;

    public void processDataRecord(DataRecord record) {
        try {
            log.debug("开始处理数据记录: businessId={}", record.getBusinessId());

            // 1. 获取依赖数据
            Map<String, Object> dependencies = resolveDependencies(record);

            // 2. 执行规则引擎
            ProcessingResult result = ruleEngineService.executeRules(record, dependencies);

            // 3. 批量存储结果
            batchStorageService.addToBatch(result);

            log.debug("数据记录处理完成: businessId={}", record.getBusinessId());

        } catch (DependencyNotReadyException e) {
            log.warn("依赖数据未就绪，延迟重试: businessId={}, missingDependencies={}", 
                     record.getBusinessId(), e.getMissingDependencies());
            scheduleRetry(record, e.getMissingDependencies());
        } catch (Exception e) {
            log.error("数据记录处理失败: businessId={}", record.getBusinessId(), e);
            throw e;
        }
    }

    private Map<String, Object> resolveDependencies(DataRecord record) throws DependencyNotReadyException {
        if (record.getDependencyIds() == null || record.getDependencyIds().isEmpty()) {
            return new HashMap<>();
        }

        return dependencyResolver.resolveDependencies(record);
    }

    private void scheduleRetry(DataRecord record, List<String> missingDependencies) {
        try {
            log.info("调度重试任务: businessId={}, missingDependencies={}", 
                     record.getBusinessId(), missingDependencies);

            // 发送到重试主题，延迟处理
            kafkaTemplate.send("data-retry", record.getBusinessId(), record);

        } catch (Exception e) {
            log.error("调度重试任务失败: businessId={}", record.getBusinessId(), e);
        }
    }

    public void sendToErrorTopic(DataRecord record, String errorMessage) {
        try {
            Map<String, Object> errorData = new HashMap<>();
            errorData.put("businessId", record.getBusinessId());
            errorData.put("errorMessage", errorMessage);
            errorData.put("originalData", record);
            errorData.put("timestamp", System.currentTimeMillis());

            String errorJson = com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(errorData);
            
            stringKafkaTemplate.send("error-handling", record.getBusinessId(), errorJson);
            
            log.info("发送错误消息到错误处理主题: businessId={}", record.getBusinessId());

        } catch (Exception e) {
            log.error("发送错误消息失败: businessId={}", record.getBusinessId(), e);
        }
    }

    public void handleFinalFailure(DataRecord record, Exception e) {
        try {
            log.error("处理最终失败的数据记录: businessId={}", record.getBusinessId());

            // 记录到失败数据表
            recordFailedData(record, e);

            // 发送告警通知
            sendFailureAlert(record, e);

            // 更新任务统计信息
            updateTaskFailureStats(record);

        } catch (Exception handleError) {
            log.error("处理最终失败时发生异常: businessId={}", record.getBusinessId(), handleError);
        }
    }

    public void updateTaskStatus(String statusMessage) {
        try {
            // 解析状态消息 (假设是JSON格式)
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            Map<String, Object> statusData = objectMapper.readValue(statusMessage, Map.class);

            String taskId = (String) statusData.get("taskId");
            String status = (String) statusData.get("status");

            if (taskId != null && status != null) {
                String key = "task:status:" + taskId;
                redisUtil.setex(key, statusData, 24 * 60 * 60); // 24小时过期
                
                log.debug("更新任务状态: taskId={}, status={}", taskId, status);
            }

        } catch (Exception e) {
            log.error("解析和更新任务状态失败: statusMessage={}", statusMessage, e);
        }
    }

    private void recordFailedData(DataRecord record, Exception e) {
        // TODO: 实现失败数据记录到数据库
        log.info("记录失败数据: businessId={}, error={}", record.getBusinessId(), e.getMessage());
    }

    private void sendFailureAlert(DataRecord record, Exception e) {
        // TODO: 实现告警通知机制
        log.warn("发送失败告警: businessId={}, error={}", record.getBusinessId(), e.getMessage());
    }

    private void updateTaskFailureStats(DataRecord record) {
        // TODO: 更新任务失败统计信息
        log.debug("更新任务失败统计: businessId={}", record.getBusinessId());
    }

    // 依赖数据解析异常类
    public static class DependencyNotReadyException extends Exception {
        private final List<String> missingDependencies;

        public DependencyNotReadyException(String message, List<String> missingDependencies) {
            super(message);
            this.missingDependencies = missingDependencies;
        }

        public List<String> getMissingDependencies() {
            return missingDependencies;
        }
    }

    // 处理结果类 (简化版本)
    public static class ProcessingResult {
        private final DataRecord record;
        private final boolean success;
        private final String errorMessage;
        private final Map<String, Object> metadata;

        public ProcessingResult(DataRecord record, boolean success, String errorMessage, Map<String, Object> metadata) {
            this.record = record;
            this.success = success;
            this.errorMessage = errorMessage;
            this.metadata = metadata;
        }

        // Getters
        public DataRecord getRecord() { return record; }
        public boolean isSuccess() { return success; }
        public String getErrorMessage() { return errorMessage; }
        public Map<String, Object> getMetadata() { return metadata; }
    }
}