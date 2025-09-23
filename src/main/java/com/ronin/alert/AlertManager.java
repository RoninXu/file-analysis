package com.ronin.alert;

import com.ronin.logging.StructuredLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 告警管理器
 * 统一管理系统告警的发送和处理
 */
@Component
public class AlertManager {

    private static final Logger log = LoggerFactory.getLogger(AlertManager.class);

    @Autowired
    private StructuredLogger structuredLogger;

    // 告警处理器列表
    private final List<AlertHandler> alertHandlers = new CopyOnWriteArrayList<>();
    
    // 告警去重缓存（防止短时间内重复告警）
    private final Map<String, LocalDateTime> alertDeduplicationCache = new ConcurrentHashMap<>();
    
    // 告警统计
    private final Map<AlertLevel, Integer> alertCounts = new ConcurrentHashMap<>();
    
    // 告警级别枚举
    public enum AlertLevel {
        LOW(1),
        MEDIUM(2), 
        HIGH(3),
        CRITICAL(4);
        
        private final int priority;
        
        AlertLevel(int priority) {
            this.priority = priority;
        }
        
        public int getPriority() {
            return priority;
        }
    }

    /**
     * 注册告警处理器
     */
    public void registerAlertHandler(AlertHandler handler) {
        alertHandlers.add(handler);
        log.info("注册告警处理器: {}", handler.getClass().getSimpleName());
    }

    /**
     * 发送告警
     */
    @Async("eventProcessingExecutor")
    public void sendAlert(AlertLevel level, String title, String message, Map<String, Object> context) {
        Alert alert = new Alert(level, title, message, context);
        sendAlert(alert);
    }

    /**
     * 发送告警对象
     */
    @Async("eventProcessingExecutor")
    public void sendAlert(Alert alert) {
        try {
            // 检查是否需要去重
            if (shouldDeduplicateAlert(alert)) {
                log.debug("告警去重，跳过发送: {}", alert.getTitle());
                return;
            }

            // 记录告警到日志
            logAlert(alert);
            
            // 更新告警统计
            updateAlertStatistics(alert);
            
            // 发送给所有注册的处理器
            for (AlertHandler handler : alertHandlers) {
                try {
                    if (handler.canHandle(alert)) {
                        handler.handle(alert);
                        log.debug("告警已发送给处理器: handler={}, alert={}", 
                                handler.getClass().getSimpleName(), alert.getTitle());
                    }
                } catch (Exception e) {
                    log.error("告警处理器执行失败: handler={}, alert={}", 
                            handler.getClass().getSimpleName(), alert.getTitle(), e);
                }
            }
            
            log.info("告警发送完成: level={}, title={}", alert.getLevel(), alert.getTitle());
            
        } catch (Exception e) {
            log.error("发送告警失败: alert={}", alert.getTitle(), e);
        }
    }

    /**
     * 发送系统性能告警
     */
    public void sendPerformanceAlert(String metric, double currentValue, double threshold, String unit) {
        Map<String, Object> context = new HashMap<>();
        context.put("metric", metric);
        context.put("currentValue", currentValue);
        context.put("threshold", threshold);
        context.put("unit", unit);
        
        AlertLevel level = currentValue > threshold * 1.5 ? AlertLevel.HIGH : AlertLevel.MEDIUM;
        String message = String.format("性能指标异常: %s当前值%.2f%s，超过阈值%.2f%s", 
                                      metric, currentValue, unit, threshold, unit);
        
        sendAlert(level, "系统性能告警", message, context);
    }

    /**
     * 发送业务异常告警
     */
    public void sendBusinessAlert(String operation, String errorMessage, String taskId, Map<String, Object> details) {
        Map<String, Object> context = new HashMap<>();
        context.put("operation", operation);
        context.put("errorMessage", errorMessage);
        context.put("taskId", taskId);
        if (details != null) {
            context.put("details", details);
        }
        
        String message = String.format("业务操作异常: %s - %s", operation, errorMessage);
        sendAlert(AlertLevel.HIGH, "业务异常告警", message, context);
    }

    /**
     * 发送资源不足告警
     */
    public void sendResourceAlert(String resourceType, double usage, double threshold) {
        Map<String, Object> context = new HashMap<>();
        context.put("resourceType", resourceType);
        context.put("usage", usage);
        context.put("threshold", threshold);
        
        AlertLevel level = usage > 90 ? AlertLevel.CRITICAL : AlertLevel.HIGH;
        String message = String.format("%s使用率过高: %.2f%%，阈值%.2f%%", 
                                      resourceType, usage, threshold);
        
        sendAlert(level, "资源不足告警", message, context);
    }

    /**
     * 发送连接异常告警
     */
    public void sendConnectionAlert(String service, String errorMessage, int retryCount) {
        Map<String, Object> context = new HashMap<>();
        context.put("service", service);
        context.put("errorMessage", errorMessage);
        context.put("retryCount", retryCount);
        
        AlertLevel level = retryCount > 3 ? AlertLevel.CRITICAL : AlertLevel.HIGH;
        String message = String.format("%s连接异常: %s (重试%d次)", service, errorMessage, retryCount);
        
        sendAlert(level, "服务连接告警", message, context);
    }

    /**
     * 发送任务执行异常告警
     */
    public void sendTaskAlert(String taskId, String taskType, String status, String errorMessage) {
        Map<String, Object> context = new HashMap<>();
        context.put("taskId", taskId);
        context.put("taskType", taskType);
        context.put("status", status);
        context.put("errorMessage", errorMessage);
        
        AlertLevel level = "FAILED".equals(status) ? AlertLevel.HIGH : AlertLevel.MEDIUM;
        String message = String.format("任务执行异常: %s (%s) - %s", taskType, taskId, errorMessage);
        
        sendAlert(level, "任务执行告警", message, context);
    }

    /**
     * 检查是否应该去重告警
     */
    private boolean shouldDeduplicateAlert(Alert alert) {
        String deduplicationKey = generateDeduplicationKey(alert);
        LocalDateTime lastAlertTime = alertDeduplicationCache.get(deduplicationKey);
        LocalDateTime now = LocalDateTime.now();
        
        // 5分钟内的相同告警进行去重
        if (lastAlertTime != null && lastAlertTime.plusMinutes(5).isAfter(now)) {
            return true;
        }
        
        // 更新去重缓存
        alertDeduplicationCache.put(deduplicationKey, now);
        
        // 清理过期的去重记录
        cleanupDeduplicationCache();
        
        return false;
    }

    /**
     * 生成去重key
     */
    private String generateDeduplicationKey(Alert alert) {
        return alert.getLevel().name() + ":" + alert.getTitle().hashCode();
    }

    /**
     * 清理去重缓存
     */
    private void cleanupDeduplicationCache() {
        LocalDateTime cutoffTime = LocalDateTime.now().minusHours(1);
        alertDeduplicationCache.entrySet().removeIf(entry -> entry.getValue().isBefore(cutoffTime));
    }

    /**
     * 记录告警到日志
     */
    private void logAlert(Alert alert) {
        Map<String, Object> logContext = new HashMap<>();
        logContext.put("alertLevel", alert.getLevel().name());
        logContext.put("title", alert.getTitle());
        logContext.put("message", alert.getMessage());
        logContext.put("context", alert.getContext());
        
        structuredLogger.logSecurity("ALERT_SENT", alert.getLevel().name(), alert.getMessage(), logContext);
    }

    /**
     * 更新告警统计
     */
    private void updateAlertStatistics(Alert alert) {
        alertCounts.merge(alert.getLevel(), 1, Integer::sum);
    }

    /**
     * 获取告警统计信息
     */
    public Map<String, Object> getAlertStatistics() {
        Map<String, Object> stats = new HashMap<>();
        
        for (AlertLevel level : AlertLevel.values()) {
            stats.put(level.name().toLowerCase() + "_count", alertCounts.getOrDefault(level, 0));
        }
        
        stats.put("total_count", alertCounts.values().stream().mapToInt(Integer::intValue).sum());
        stats.put("handlers_count", alertHandlers.size());
        stats.put("deduplication_cache_size", alertDeduplicationCache.size());
        stats.put("timestamp", LocalDateTime.now());
        
        return stats;
    }

    /**
     * 重置告警统计
     */
    public void resetAlertStatistics() {
        alertCounts.clear();
        log.info("告警统计已重置");
    }

    /**
     * 测试告警系统
     */
    public void sendTestAlert() {
        Map<String, Object> context = new HashMap<>();
        context.put("test", true);
        context.put("timestamp", LocalDateTime.now());
        
        sendAlert(AlertLevel.LOW, "告警系统测试", "这是一条测试告警消息", context);
    }

    /**
     * 告警对象类
     */
    public static class Alert {
        private final AlertLevel level;
        private final String title;
        private final String message;
        private final Map<String, Object> context;
        private final LocalDateTime timestamp;

        public Alert(AlertLevel level, String title, String message, Map<String, Object> context) {
            this.level = level;
            this.title = title;
            this.message = message;
            this.context = context != null ? context : new HashMap<>();
            this.timestamp = LocalDateTime.now();
        }

        // Getters
        public AlertLevel getLevel() { return level; }
        public String getTitle() { return title; }
        public String getMessage() { return message; }
        public Map<String, Object> getContext() { return context; }
        public LocalDateTime getTimestamp() { return timestamp; }

        @Override
        public String toString() {
            return String.format("Alert{level=%s, title='%s', timestamp=%s}", 
                               level, title, timestamp);
        }
    }

    /**
     * 告警处理器接口
     */
    public interface AlertHandler {
        /**
         * 判断是否能处理该告警
         */
        boolean canHandle(Alert alert);
        
        /**
         * 处理告警
         */
        void handle(Alert alert);
        
        /**
         * 获取处理器名称
         */
        String getName();
    }
}