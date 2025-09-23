package com.ronin.health;

import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 系统健康检查指示器
 * 检查各个组件的健康状态
 */
@Component
public class SystemHealthIndicator implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(SystemHealthIndicator.class);

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RedisUtil redisUtil;

    // 健康检查缓存，避免频繁检查
    private volatile Health lastHealthStatus = Health.up().build();
    private volatile LocalDateTime lastCheckTime = LocalDateTime.now();
    private static final Duration HEALTH_CHECK_CACHE_DURATION = Duration.ofSeconds(30);

    @Override
    public Health health() {
        try {
            // 如果缓存还有效，直接返回缓存结果
            if (isHealthCheckCacheValid()) {
                return lastHealthStatus;
            }

            Map<String, Object> details = new HashMap<>();
            boolean overallHealthy = true;

            // 1. 检查数据库连接
            HealthCheckResult dbHealth = checkDatabaseHealth();
            details.put("database", dbHealth.getDetails());
            if (!dbHealth.isHealthy()) {
                overallHealthy = false;
            }

            // 2. 检查Redis连接
            HealthCheckResult redisHealth = checkRedisHealth();
            details.put("redis", redisHealth.getDetails());
            if (!redisHealth.isHealthy()) {
                overallHealthy = false;
            }

            // 3. 检查磁盘空间
            HealthCheckResult diskHealth = checkDiskSpace();
            details.put("disk", diskHealth.getDetails());
            if (!diskHealth.isHealthy()) {
                overallHealthy = false;
            }

            // 4. 检查内存使用
            HealthCheckResult memoryHealth = checkMemoryUsage();
            details.put("memory", memoryHealth.getDetails());
            if (!memoryHealth.isHealthy()) {
                overallHealthy = false;
            }

            // 5. 检查线程状态
            HealthCheckResult threadHealth = checkThreadStatus();
            details.put("threads", threadHealth.getDetails());
            if (!threadHealth.isHealthy()) {
                overallHealthy = false;
            }

            // 6. 添加系统信息
            details.put("system", getSystemInfo());

            // 构建健康状态
            Health.Builder healthBuilder = overallHealthy ? Health.up() : Health.down();
            lastHealthStatus = healthBuilder.withDetails(details).build();
            lastCheckTime = LocalDateTime.now();

            return lastHealthStatus;

        } catch (Exception e) {
            log.error("系统健康检查失败", e);
            
            Map<String, Object> errorDetails = new HashMap<>();
            errorDetails.put("error", e.getMessage());
            errorDetails.put("timestamp", LocalDateTime.now());
            
            lastHealthStatus = Health.down()
                    .withDetails(errorDetails)
                    .build();
            lastCheckTime = LocalDateTime.now();
            
            return lastHealthStatus;
        }
    }

    /**
     * 检查数据库健康状态
     */
    private HealthCheckResult checkDatabaseHealth() {
        Map<String, Object> details = new HashMap<>();
        long startTime = System.currentTimeMillis();
        
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            
            // 执行简单查询测试连接
            boolean result = statement.execute("SELECT 1");
            long responseTime = System.currentTimeMillis() - startTime;
            
            details.put("status", "UP");
            details.put("responseTime", responseTime + "ms");
            details.put("validationQuery", "SELECT 1");
            details.put("timestamp", LocalDateTime.now());
            
            // 如果响应时间超过5秒，认为性能有问题
            boolean healthy = responseTime < 5000;
            if (!healthy) {
                details.put("warning", "数据库响应时间过长: " + responseTime + "ms");
            }
            
            log.debug("数据库健康检查完成: responseTime={}ms", responseTime);
            return new HealthCheckResult(healthy, details);
            
        } catch (Exception e) {
            long responseTime = System.currentTimeMillis() - startTime;
            details.put("status", "DOWN");
            details.put("error", e.getMessage());
            details.put("responseTime", responseTime + "ms");
            details.put("timestamp", LocalDateTime.now());
            
            log.error("数据库健康检查失败", e);
            return new HealthCheckResult(false, details);
        }
    }

    /**
     * 检查Redis健康状态
     */
    private HealthCheckResult checkRedisHealth() {
        Map<String, Object> details = new HashMap<>();
        long startTime = System.currentTimeMillis();
        
        try {
            // 测试Redis连接
            String testKey = "health:check:" + System.currentTimeMillis();
            String testValue = "test";
            
            // 写入测试
            redisUtil.set(testKey, testValue, Duration.ofSeconds(10));
            
            // 读取测试
            Object retrievedValue = redisUtil.get(testKey);
            
            // 删除测试数据
            redisUtil.delete(testKey);
            
            long responseTime = System.currentTimeMillis() - startTime;
            
            boolean healthy = testValue.equals(retrievedValue) && responseTime < 3000;
            
            details.put("status", healthy ? "UP" : "DOWN");
            details.put("responseTime", responseTime + "ms");
            details.put("operation", "set/get/delete");
            details.put("timestamp", LocalDateTime.now());
            
            if (!healthy) {
                if (!testValue.equals(retrievedValue)) {
                    details.put("error", "Redis读写测试失败");
                } else {
                    details.put("warning", "Redis响应时间过长: " + responseTime + "ms");
                }
            }
            
            log.debug("Redis健康检查完成: responseTime={}ms", responseTime);
            return new HealthCheckResult(healthy, details);
            
        } catch (Exception e) {
            long responseTime = System.currentTimeMillis() - startTime;
            details.put("status", "DOWN");
            details.put("error", e.getMessage());
            details.put("responseTime", responseTime + "ms");
            details.put("timestamp", LocalDateTime.now());
            
            log.error("Redis健康检查失败", e);
            return new HealthCheckResult(false, details);
        }
    }

    /**
     * 检查磁盘空间
     */
    private HealthCheckResult checkDiskSpace() {
        Map<String, Object> details = new HashMap<>();
        
        try {
            java.io.File root = new java.io.File("/");
            long totalSpace = root.getTotalSpace();
            long freeSpace = root.getFreeSpace();
            long usedSpace = totalSpace - freeSpace;
            
            double usagePercentage = (double) usedSpace / totalSpace * 100;
            
            details.put("total", formatBytes(totalSpace));
            details.put("free", formatBytes(freeSpace));
            details.put("used", formatBytes(usedSpace));
            details.put("usagePercentage", String.format("%.2f%%", usagePercentage));
            details.put("timestamp", LocalDateTime.now());
            
            // 如果磁盘使用率超过90%，认为不健康
            boolean healthy = usagePercentage < 90.0;
            details.put("status", healthy ? "UP" : "DOWN");
            
            if (!healthy) {
                details.put("warning", "磁盘空间不足，使用率: " + String.format("%.2f%%", usagePercentage));
            }
            
            log.debug("磁盘空间检查完成: usage={}%", String.format("%.2f", usagePercentage));
            return new HealthCheckResult(healthy, details);
            
        } catch (Exception e) {
            details.put("status", "DOWN");
            details.put("error", e.getMessage());
            details.put("timestamp", LocalDateTime.now());
            
            log.error("磁盘空间检查失败", e);
            return new HealthCheckResult(false, details);
        }
    }

    /**
     * 检查内存使用情况
     */
    private HealthCheckResult checkMemoryUsage() {
        Map<String, Object> details = new HashMap<>();
        
        try {
            Runtime runtime = Runtime.getRuntime();
            long maxMemory = runtime.maxMemory();
            long totalMemory = runtime.totalMemory();
            long freeMemory = runtime.freeMemory();
            long usedMemory = totalMemory - freeMemory;
            
            double usagePercentage = (double) usedMemory / maxMemory * 100;
            
            details.put("max", formatBytes(maxMemory));
            details.put("total", formatBytes(totalMemory));
            details.put("free", formatBytes(freeMemory));
            details.put("used", formatBytes(usedMemory));
            details.put("usagePercentage", String.format("%.2f%%", usagePercentage));
            details.put("timestamp", LocalDateTime.now());
            
            // 如果内存使用率超过85%，认为不健康
            boolean healthy = usagePercentage < 85.0;
            details.put("status", healthy ? "UP" : "DOWN");
            
            if (!healthy) {
                details.put("warning", "内存使用率过高: " + String.format("%.2f%%", usagePercentage));
            }
            
            log.debug("内存使用检查完成: usage={}%", String.format("%.2f", usagePercentage));
            return new HealthCheckResult(healthy, details);
            
        } catch (Exception e) {
            details.put("status", "DOWN");
            details.put("error", e.getMessage());
            details.put("timestamp", LocalDateTime.now());
            
            log.error("内存使用检查失败", e);
            return new HealthCheckResult(false, details);
        }
    }

    /**
     * 检查线程状态
     */
    private HealthCheckResult checkThreadStatus() {
        Map<String, Object> details = new HashMap<>();
        
        try {
            ThreadGroup rootGroup = Thread.currentThread().getThreadGroup();
            while (rootGroup.getParent() != null) {
                rootGroup = rootGroup.getParent();
            }
            
            int activeThreads = rootGroup.activeCount();
            Thread[] threads = new Thread[activeThreads * 2]; // 给一些余量
            int actualThreadCount = rootGroup.enumerate(threads, true);
            
            // 统计线程状态
            Map<Thread.State, Integer> threadStates = new HashMap<>();
            for (int i = 0; i < actualThreadCount; i++) {
                if (threads[i] != null) {
                    Thread.State state = threads[i].getState();
                    threadStates.merge(state, 1, Integer::sum);
                }
            }
            
            details.put("activeThreads", activeThreads);
            details.put("actualThreadCount", actualThreadCount);
            details.put("threadStates", threadStates);
            details.put("timestamp", LocalDateTime.now());
            
            // 如果活跃线程数超过1000，可能有问题
            boolean healthy = activeThreads < 1000;
            details.put("status", healthy ? "UP" : "DOWN");
            
            if (!healthy) {
                details.put("warning", "活跃线程数过多: " + activeThreads);
            }
            
            // 检查是否有死锁线程
            Integer blockedThreads = threadStates.get(Thread.State.BLOCKED);
            if (blockedThreads != null && blockedThreads > activeThreads * 0.1) {
                details.put("warning", "阻塞线程数较多: " + blockedThreads);
                healthy = false;
            }
            
            log.debug("线程状态检查完成: activeThreads={}", activeThreads);
            return new HealthCheckResult(healthy, details);
            
        } catch (Exception e) {
            details.put("status", "DOWN");
            details.put("error", e.getMessage());
            details.put("timestamp", LocalDateTime.now());
            
            log.error("线程状态检查失败", e);
            return new HealthCheckResult(false, details);
        }
    }

    /**
     * 获取系统信息
     */
    private Map<String, Object> getSystemInfo() {
        Map<String, Object> systemInfo = new HashMap<>();
        
        systemInfo.put("javaVersion", System.getProperty("java.version"));
        systemInfo.put("javaVendor", System.getProperty("java.vendor"));
        systemInfo.put("osName", System.getProperty("os.name"));
        systemInfo.put("osVersion", System.getProperty("os.version"));
        systemInfo.put("osArch", System.getProperty("os.arch"));
        systemInfo.put("availableProcessors", Runtime.getRuntime().availableProcessors());
        systemInfo.put("uptime", getApplicationUptime());
        systemInfo.put("timestamp", LocalDateTime.now());
        
        return systemInfo;
    }

    /**
     * 检查健康检查缓存是否有效
     */
    private boolean isHealthCheckCacheValid() {
        return Duration.between(lastCheckTime, LocalDateTime.now()).compareTo(HEALTH_CHECK_CACHE_DURATION) < 0;
    }

    /**
     * 格式化字节数
     */
    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp - 1) + "";
        return String.format("%.2f %sB", bytes / Math.pow(1024, exp), pre);
    }

    /**
     * 获取应用运行时间
     */
    private String getApplicationUptime() {
        long uptimeMillis = java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime();
        long days = uptimeMillis / (24 * 60 * 60 * 1000);
        long hours = (uptimeMillis % (24 * 60 * 60 * 1000)) / (60 * 60 * 1000);
        long minutes = (uptimeMillis % (60 * 60 * 1000)) / (60 * 1000);
        
        return String.format("%d天 %d小时 %d分钟", days, hours, minutes);
    }

    /**
     * 健康检查结果内部类
     */
    private static class HealthCheckResult {
        private final boolean healthy;
        private final Map<String, Object> details;

        public HealthCheckResult(boolean healthy, Map<String, Object> details) {
            this.healthy = healthy;
            this.details = details;
        }

        public boolean isHealthy() {
            return healthy;
        }

        public Map<String, Object> getDetails() {
            return details;
        }
    }
}