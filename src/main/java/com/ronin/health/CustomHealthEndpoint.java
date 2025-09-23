package com.ronin.health;

import com.ronin.monitoring.BusinessMetricsCollector;
import com.ronin.monitoring.TaskExecutionMonitor;
import com.ronin.service.InstanceCoordinationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 自定义健康检查端点
 * 提供更详细的系统健康状态信息
 */
@Component
@Endpoint(id = "system-health")
public class CustomHealthEndpoint {

    private static final Logger log = LoggerFactory.getLogger(CustomHealthEndpoint.class);

    @Autowired
    private SystemHealthIndicator systemHealthIndicator;

    @Autowired
    private BusinessMetricsCollector businessMetricsCollector;

    @Autowired
    private TaskExecutionMonitor taskExecutionMonitor;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    /**
     * 获取完整的系统健康状态
     */
    @ReadOperation
    public Map<String, Object> health() {
        Map<String, Object> healthInfo = new HashMap<>();
        
        try {
            // 基础健康检查
            Health systemHealth = systemHealthIndicator.health();
            healthInfo.put("system", systemHealth);
            
            // 实例信息
            healthInfo.put("instance", getInstanceInfo());
            
            // 业务状态
            healthInfo.put("business", getBusinessStatus());
            
            // 任务执行状态
            healthInfo.put("tasks", getTaskExecutionStatus());
            
            // 资源使用情况
            healthInfo.put("resources", getResourceUsage());
            
            // 集群状态
            healthInfo.put("cluster", getClusterStatus());
            
            healthInfo.put("timestamp", LocalDateTime.now());
            healthInfo.put("status", determineOverallStatus(systemHealth));
            
        } catch (Exception e) {
            log.error("获取系统健康状态失败", e);
            healthInfo.put("status", "ERROR");
            healthInfo.put("error", e.getMessage());
            healthInfo.put("timestamp", LocalDateTime.now());
        }
        
        return healthInfo;
    }

    /**
     * 获取特定组件的健康状态
     */
    @ReadOperation
    public Map<String, Object> health(@Selector String component) {
        Map<String, Object> componentHealth = new HashMap<>();
        
        try {
            switch (component.toLowerCase()) {
                case "system":
                    componentHealth = Map.of("component", "system", "health", systemHealthIndicator.health());
                    break;
                case "business":
                    componentHealth = Map.of("component", "business", "status", getBusinessStatus());
                    break;
                case "tasks":
                    componentHealth = Map.of("component", "tasks", "status", getTaskExecutionStatus());
                    break;
                case "resources":
                    componentHealth = Map.of("component", "resources", "status", getResourceUsage());
                    break;
                case "cluster":
                    componentHealth = Map.of("component", "cluster", "status", getClusterStatus());
                    break;
                default:
                    componentHealth.put("error", "未知的组件: " + component);
                    componentHealth.put("available", java.util.List.of("system", "business", "tasks", "resources", "cluster"));
            }
            
            componentHealth.put("timestamp", LocalDateTime.now());
            
        } catch (Exception e) {
            log.error("获取组件健康状态失败: component={}", component, e);
            componentHealth.put("error", e.getMessage());
            componentHealth.put("timestamp", LocalDateTime.now());
        }
        
        return componentHealth;
    }

    /**
     * 获取实例信息
     */
    private Map<String, Object> getInstanceInfo() {
        Map<String, Object> instanceInfo = new HashMap<>();
        
        try {
            String instanceId = instanceCoordinationService.getInstanceId();
            boolean isLeader = instanceCoordinationService.isLeader();
            
            instanceInfo.put("instanceId", instanceId);
            instanceInfo.put("isLeader", isLeader);
            instanceInfo.put("role", isLeader ? "LEADER" : "FOLLOWER");
            instanceInfo.put("applicationName", "file-analysis-system");
            instanceInfo.put("version", "1.0.0");
            instanceInfo.put("profile", System.getProperty("spring.profiles.active", "default"));
            
        } catch (Exception e) {
            log.error("获取实例信息失败", e);
            instanceInfo.put("error", e.getMessage());
        }
        
        return instanceInfo;
    }

    /**
     * 获取业务状态
     */
    private Map<String, Object> getBusinessStatus() {
        Map<String, Object> businessStatus = new HashMap<>();
        
        try {
            // 触发业务指标收集
            businessMetricsCollector.collectBusinessMetrics();
            
            businessStatus.put("status", "RUNNING");
            businessStatus.put("description", "业务处理正常运行");
            businessStatus.put("lastMetricsUpdate", LocalDateTime.now());
            
            // 可以添加更多业务相关的状态信息
            businessStatus.put("metricsCollectionEnabled", true);
            
        } catch (Exception e) {
            log.error("获取业务状态失败", e);
            businessStatus.put("status", "ERROR");
            businessStatus.put("error", e.getMessage());
        }
        
        return businessStatus;
    }

    /**
     * 获取任务执行状态
     */
    private Map<String, Object> getTaskExecutionStatus() {
        Map<String, Object> taskStatus = new HashMap<>();
        
        try {
            Map<String, Object> activeTasksInfo = taskExecutionMonitor.getActiveTasksInfo();
            
            taskStatus.put("activeTasks", activeTasksInfo.size());
            taskStatus.put("activeTasksInfo", activeTasksInfo);
            taskStatus.put("status", activeTasksInfo.isEmpty() ? "IDLE" : "PROCESSING");
            
        } catch (Exception e) {
            log.error("获取任务执行状态失败", e);
            taskStatus.put("status", "ERROR");
            taskStatus.put("error", e.getMessage());
        }
        
        return taskStatus;
    }

    /**
     * 获取资源使用情况
     */
    private Map<String, Object> getResourceUsage() {
        Map<String, Object> resourceUsage = new HashMap<>();
        
        try {
            // JVM内存使用情况
            Runtime runtime = Runtime.getRuntime();
            Map<String, Object> memory = new HashMap<>();
            memory.put("maxMemory", formatBytes(runtime.maxMemory()));
            memory.put("totalMemory", formatBytes(runtime.totalMemory()));
            memory.put("freeMemory", formatBytes(runtime.freeMemory()));
            memory.put("usedMemory", formatBytes(runtime.totalMemory() - runtime.freeMemory()));
            
            double memoryUsagePercentage = (double)(runtime.totalMemory() - runtime.freeMemory()) / runtime.maxMemory() * 100;
            memory.put("usagePercentage", String.format("%.2f%%", memoryUsagePercentage));
            
            resourceUsage.put("memory", memory);
            
            // 线程信息
            Map<String, Object> threads = new HashMap<>();
            threads.put("activeCount", Thread.activeCount());
            threads.put("peakCount", java.lang.management.ManagementFactory.getThreadMXBean().getPeakThreadCount());
            threads.put("totalStarted", java.lang.management.ManagementFactory.getThreadMXBean().getTotalStartedThreadCount());
            
            resourceUsage.put("threads", threads);
            
            // CPU信息
            Map<String, Object> cpu = new HashMap<>();
            cpu.put("availableProcessors", runtime.availableProcessors());
            cpu.put("systemLoadAverage", java.lang.management.ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage());
            
            resourceUsage.put("cpu", cpu);
            
            // GC信息
            Map<String, Object> gc = new HashMap<>();
            java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().forEach(gcBean -> {
                Map<String, Object> gcInfo = new HashMap<>();
                gcInfo.put("collectionCount", gcBean.getCollectionCount());
                gcInfo.put("collectionTime", gcBean.getCollectionTime() + "ms");
                gc.put(gcBean.getName(), gcInfo);
            });
            
            resourceUsage.put("gc", gc);
            
        } catch (Exception e) {
            log.error("获取资源使用情况失败", e);
            resourceUsage.put("error", e.getMessage());
        }
        
        return resourceUsage;
    }

    /**
     * 获取集群状态
     */
    private Map<String, Object> getClusterStatus() {
        Map<String, Object> clusterStatus = new HashMap<>();
        
        try {
            String instanceId = instanceCoordinationService.getInstanceId();
            boolean isLeader = instanceCoordinationService.isLeader();
            
            clusterStatus.put("currentInstance", instanceId);
            clusterStatus.put("isLeader", isLeader);
            clusterStatus.put("clusterMode", "ACTIVE");
            
            // 可以添加更多集群相关信息
            clusterStatus.put("coordinationService", "REDIS");
            clusterStatus.put("lastLeaderElection", "未实现"); // 如果有的话
            
        } catch (Exception e) {
            log.error("获取集群状态失败", e);
            clusterStatus.put("error", e.getMessage());
        }
        
        return clusterStatus;
    }

    /**
     * 确定总体健康状态
     */
    private String determineOverallStatus(Health systemHealth) {
        if (systemHealth.getStatus().equals(org.springframework.boot.actuate.health.Status.UP)) {
            return "HEALTHY";
        } else if (systemHealth.getStatus().equals(org.springframework.boot.actuate.health.Status.DOWN)) {
            return "UNHEALTHY";
        } else {
            return "UNKNOWN";
        }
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
}