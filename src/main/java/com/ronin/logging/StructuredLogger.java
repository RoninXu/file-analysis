package com.ronin.logging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 结构化日志记录器
 * 提供统一的结构化日志输出格式
 */
@Component
public class StructuredLogger {

    private static final Logger log = LoggerFactory.getLogger(StructuredLogger.class);
    
    private final ObjectMapper objectMapper;
    
    // 日志级别枚举
    public enum LogLevel {
        DEBUG, INFO, WARN, ERROR
    }
    
    // 日志类型枚举
    public enum LogType {
        BUSINESS,           // 业务日志
        SYSTEM,            // 系统日志
        PERFORMANCE,       // 性能日志
        SECURITY,          // 安全日志
        AUDIT,             // 审计日志
        ERROR,             // 错误日志
        API,               // API访问日志
        DATABASE,          // 数据库操作日志
        CACHE,             // 缓存操作日志
        MQ                 // 消息队列日志
    }

    @Autowired
    public StructuredLogger(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 记录业务日志
     */
    public void logBusiness(String operation, String message, Map<String, Object> data) {
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.BUSINESS)
                .setOperation(operation)
                .setMessage(message)
                .setData(data);
        
        writeLog(LogLevel.INFO, logEntry);
    }

    /**
     * 记录API访问日志
     */
    public void logApiAccess(String method, String path, String userAgent, 
                            long responseTime, int statusCode, Map<String, Object> requestData) {
        Map<String, Object> apiData = new HashMap<>();
        apiData.put("method", method);
        apiData.put("path", path);
        apiData.put("userAgent", userAgent);
        apiData.put("responseTime", responseTime);
        apiData.put("statusCode", statusCode);
        if (requestData != null) {
            apiData.put("requestData", requestData);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.API)
                .setOperation("api_access")
                .setMessage(String.format("%s %s - %d (%dms)", method, path, statusCode, responseTime))
                .setData(apiData);
        
        writeLog(LogLevel.INFO, logEntry);
    }

    /**
     * 记录数据库操作日志
     */
    public void logDatabaseOperation(String operation, String table, long executionTime, 
                                   boolean success, String errorMessage) {
        Map<String, Object> dbData = new HashMap<>();
        dbData.put("operation", operation);
        dbData.put("table", table);
        dbData.put("executionTime", executionTime);
        dbData.put("success", success);
        if (errorMessage != null) {
            dbData.put("errorMessage", errorMessage);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.DATABASE)
                .setOperation("db_" + operation.toLowerCase())
                .setMessage(String.format("Database %s on %s (%dms)", operation, table, executionTime))
                .setData(dbData);
        
        LogLevel level = success ? LogLevel.INFO : LogLevel.ERROR;
        writeLog(level, logEntry);
    }

    /**
     * 记录缓存操作日志
     */
    public void logCacheOperation(String operation, String key, boolean hit, long executionTime) {
        Map<String, Object> cacheData = new HashMap<>();
        cacheData.put("operation", operation);
        cacheData.put("key", key);
        cacheData.put("hit", hit);
        cacheData.put("executionTime", executionTime);
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.CACHE)
                .setOperation("cache_" + operation.toLowerCase())
                .setMessage(String.format("Cache %s for key %s (%s) (%dms)", 
                           operation, key, hit ? "HIT" : "MISS", executionTime))
                .setData(cacheData);
        
        writeLog(LogLevel.DEBUG, logEntry);
    }

    /**
     * 记录消息队列日志
     */
    public void logMessageQueue(String operation, String topic, String messageId, 
                               boolean success, String errorMessage) {
        Map<String, Object> mqData = new HashMap<>();
        mqData.put("operation", operation);
        mqData.put("topic", topic);
        mqData.put("messageId", messageId);
        mqData.put("success", success);
        if (errorMessage != null) {
            mqData.put("errorMessage", errorMessage);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.MQ)
                .setOperation("mq_" + operation.toLowerCase())
                .setMessage(String.format("MQ %s for topic %s (messageId: %s)", 
                           operation, topic, messageId))
                .setData(mqData);
        
        LogLevel level = success ? LogLevel.INFO : LogLevel.ERROR;
        writeLog(level, logEntry);
    }

    /**
     * 记录性能日志
     */
    public void logPerformance(String operation, long executionTime, Map<String, Object> metrics) {
        Map<String, Object> perfData = new HashMap<>();
        perfData.put("operation", operation);
        perfData.put("executionTime", executionTime);
        if (metrics != null) {
            perfData.put("metrics", metrics);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.PERFORMANCE)
                .setOperation(operation)
                .setMessage(String.format("Performance: %s executed in %dms", operation, executionTime))
                .setData(perfData);
        
        writeLog(LogLevel.INFO, logEntry);
    }

    /**
     * 记录安全日志
     */
    public void logSecurity(String event, String level, String description, Map<String, Object> context) {
        Map<String, Object> securityData = new HashMap<>();
        securityData.put("event", event);
        securityData.put("level", level);
        securityData.put("description", description);
        if (context != null) {
            securityData.put("context", context);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.SECURITY)
                .setOperation("security_event")
                .setMessage(String.format("Security Event: %s - %s", event, description))
                .setData(securityData);
        
        LogLevel logLevel = "HIGH".equals(level) ? LogLevel.ERROR : LogLevel.WARN;
        writeLog(logLevel, logEntry);
    }

    /**
     * 记录审计日志
     */
    public void logAudit(String userId, String action, String resource, String result, Map<String, Object> details) {
        Map<String, Object> auditData = new HashMap<>();
        auditData.put("userId", userId);
        auditData.put("action", action);
        auditData.put("resource", resource);
        auditData.put("result", result);
        if (details != null) {
            auditData.put("details", details);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.AUDIT)
                .setOperation("audit")
                .setMessage(String.format("Audit: User %s performed %s on %s - %s", 
                           userId, action, resource, result))
                .setData(auditData);
        
        writeLog(LogLevel.INFO, logEntry);
    }

    /**
     * 记录错误日志
     */
    public void logError(String operation, String errorMessage, Exception exception, Map<String, Object> context) {
        Map<String, Object> errorData = new HashMap<>();
        errorData.put("operation", operation);
        errorData.put("errorMessage", errorMessage);
        if (exception != null) {
            errorData.put("exceptionClass", exception.getClass().getSimpleName());
            errorData.put("stackTrace", getStackTrace(exception));
        }
        if (context != null) {
            errorData.put("context", context);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.ERROR)
                .setOperation(operation)
                .setMessage(errorMessage)
                .setData(errorData);
        
        writeLog(LogLevel.ERROR, logEntry);
    }

    /**
     * 记录系统日志
     */
    public void logSystem(String component, String message, Map<String, Object> systemInfo) {
        Map<String, Object> sysData = new HashMap<>();
        sysData.put("component", component);
        if (systemInfo != null) {
            sysData.put("systemInfo", systemInfo);
        }
        
        LogEntry logEntry = new LogEntry()
                .setLogType(LogType.SYSTEM)
                .setOperation("system_event")
                .setMessage(message)
                .setData(sysData);
        
        writeLog(LogLevel.INFO, logEntry);
    }

    /**
     * 创建日志上下文
     */
    public LogContext createContext() {
        return new LogContext(this);
    }

    /**
     * 写入结构化日志
     */
    private void writeLog(LogLevel level, LogEntry logEntry) {
        try {
            // 添加通用字段
            logEntry.setTimestamp(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                    .setLevel(level.name())
                    .setTraceId(getOrCreateTraceId())
                    .setInstanceId(getInstanceId())
                    .setThread(Thread.currentThread().getName());
            
            // 转换为JSON
            String jsonLog = objectMapper.writeValueAsString(logEntry);
            
            // 根据级别写入日志
            switch (level) {
                case DEBUG:
                    log.debug(jsonLog);
                    break;
                case INFO:
                    log.info(jsonLog);
                    break;
                case WARN:
                    log.warn(jsonLog);
                    break;
                case ERROR:
                    log.error(jsonLog);
                    break;
            }
            
        } catch (JsonProcessingException e) {
            // 如果序列化失败，使用普通日志记录
            log.error("Failed to serialize log entry: {}", logEntry.getMessage(), e);
        }
    }

    /**
     * 获取或创建跟踪ID
     */
    private String getOrCreateTraceId() {
        String traceId = MDC.get("traceId");
        if (traceId == null) {
            traceId = UUID.randomUUID().toString().replace("-", "");
            MDC.put("traceId", traceId);
        }
        return traceId;
    }

    /**
     * 获取实例ID
     */
    private String getInstanceId() {
        return MDC.get("instanceId");
    }

    /**
     * 获取异常堆栈信息
     */
    private String getStackTrace(Exception exception) {
        java.io.StringWriter sw = new java.io.StringWriter();
        java.io.PrintWriter pw = new java.io.PrintWriter(sw);
        exception.printStackTrace(pw);
        return sw.toString();
    }

    /**
     * 日志条目类
     */
    public static class LogEntry {
        private String timestamp;
        private String level;
        private String logType;
        private String operation;
        private String message;
        private String traceId;
        private String instanceId;
        private String thread;
        private Map<String, Object> data;

        // Getters and Setters with fluent interface
        public String getTimestamp() { return timestamp; }
        public LogEntry setTimestamp(String timestamp) { this.timestamp = timestamp; return this; }
        
        public String getLevel() { return level; }
        public LogEntry setLevel(String level) { this.level = level; return this; }
        
        public String getLogType() { return logType; }
        public LogEntry setLogType(LogType logType) { this.logType = logType.name(); return this; }
        
        public String getOperation() { return operation; }
        public LogEntry setOperation(String operation) { this.operation = operation; return this; }
        
        public String getMessage() { return message; }
        public LogEntry setMessage(String message) { this.message = message; return this; }
        
        public String getTraceId() { return traceId; }
        public LogEntry setTraceId(String traceId) { this.traceId = traceId; return this; }
        
        public String getInstanceId() { return instanceId; }
        public LogEntry setInstanceId(String instanceId) { this.instanceId = instanceId; return this; }
        
        public String getThread() { return thread; }
        public LogEntry setThread(String thread) { this.thread = thread; return this; }
        
        public Map<String, Object> getData() { return data; }
        public LogEntry setData(Map<String, Object> data) { this.data = data; return this; }
    }

    /**
     * 日志上下文类
     * 用于在一个操作过程中保持上下文信息
     */
    public static class LogContext implements AutoCloseable {
        private final StructuredLogger logger;
        private final String originalTraceId;
        private final Map<String, Object> contextData;
        private final long startTime;

        public LogContext(StructuredLogger logger) {
            this.logger = logger;
            this.originalTraceId = MDC.get("traceId");
            this.contextData = new HashMap<>();
            this.startTime = System.currentTimeMillis();
        }

        public LogContext withTraceId(String traceId) {
            MDC.put("traceId", traceId);
            return this;
        }

        public LogContext withData(String key, Object value) {
            contextData.put(key, value);
            return this;
        }

        public LogContext withUserId(String userId) {
            return withData("userId", userId);
        }

        public LogContext withOperation(String operation) {
            return withData("operation", operation);
        }

        public void info(String message) {
            logger.logBusiness("context_info", message, contextData);
        }

        public void error(String message, Exception exception) {
            Map<String, Object> errorContext = new HashMap<>(contextData);
            logger.logError("context_error", message, exception, errorContext);
        }

        @Override
        public void close() {
            long duration = System.currentTimeMillis() - startTime;
            Map<String, Object> perfData = new HashMap<>(contextData);
            perfData.put("duration", duration);
            
            logger.logPerformance("context_operation", duration, perfData);
            
            // 恢复原始traceId
            if (originalTraceId != null) {
                MDC.put("traceId", originalTraceId);
            } else {
                MDC.remove("traceId");
            }
        }
    }
}