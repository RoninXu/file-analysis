package com.ronin.controller;

import com.ronin.alert.AlertManager;
import com.ronin.alert.SystemMonitorAlertTrigger;
import com.ronin.monitoring.BusinessMetricsCollector;
import com.ronin.monitoring.TaskExecutionMonitor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 监控控制器
 * 提供监控相关的REST接口
 */
@RestController
@RequestMapping("/api/monitoring")
public class MonitoringController {

    @Autowired
    private AlertManager alertManager;

    @Autowired
    private BusinessMetricsCollector businessMetricsCollector;

    @Autowired
    private TaskExecutionMonitor taskExecutionMonitor;

    @Autowired
    private SystemMonitorAlertTrigger systemMonitorAlertTrigger;

    /**
     * 获取告警统计信息
     */
    @GetMapping("/alerts/statistics")
    public ResponseEntity<Map<String, Object>> getAlertStatistics() {
        return ResponseEntity.ok(alertManager.getAlertStatistics());
    }

    /**
     * 发送测试告警
     */
    @PostMapping("/alerts/test")
    public ResponseEntity<Map<String, Object>> sendTestAlert() {
        alertManager.sendTestAlert();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "测试告警已发送");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 重置告警统计
     */
    @PostMapping("/alerts/reset-statistics")
    public ResponseEntity<Map<String, Object>> resetAlertStatistics() {
        alertManager.resetAlertStatistics();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "告警统计已重置");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 手动触发业务指标收集
     */
    @PostMapping("/metrics/business/trigger")
    public ResponseEntity<Map<String, Object>> triggerBusinessMetricsCollection() {
        businessMetricsCollector.triggerMetricsCollection();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "业务指标收集已触发");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 重置业务指标
     */
    @PostMapping("/metrics/business/reset")
    public ResponseEntity<Map<String, Object>> resetBusinessMetrics() {
        businessMetricsCollector.resetMetrics();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "业务指标已重置");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 获取活跃任务信息
     */
    @GetMapping("/tasks/active")
    public ResponseEntity<Map<String, Object>> getActiveTasks() {
        return ResponseEntity.ok(taskExecutionMonitor.getActiveTasksInfo());
    }

    /**
     * 强制停止任务监控
     */
    @PostMapping("/tasks/{taskId}/force-stop")
    public ResponseEntity<Map<String, Object>> forceStopTask(@PathVariable String taskId, 
                                                           @RequestParam(defaultValue = "manual") String reason) {
        taskExecutionMonitor.forceStopTaskMonitoring(taskId, reason);
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "任务监控已强制停止");
        response.put("taskId", taskId);
        response.put("reason", reason);
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 重置任务监控统计
     */
    @PostMapping("/tasks/reset-statistics")
    public ResponseEntity<Map<String, Object>> resetTaskStatistics() {
        taskExecutionMonitor.resetMonitoringStats();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "任务监控统计已重置");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 手动触发系统资源检查
     */
    @PostMapping("/system/check")
    public ResponseEntity<Map<String, Object>> triggerSystemCheck() {
        systemMonitorAlertTrigger.triggerSystemCheck();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "系统资源检查已触发");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 获取系统资源状态
     */
    @GetMapping("/system/resources")
    public ResponseEntity<Map<String, Object>> getSystemResourceStatus() {
        return ResponseEntity.ok(systemMonitorAlertTrigger.getSystemResourceStatus());
    }

    /**
     * 重置系统监控告警缓存
     */
    @PostMapping("/system/reset-alert-cache")
    public ResponseEntity<Map<String, Object>> resetSystemAlertCache() {
        systemMonitorAlertTrigger.resetAlertCache();
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "系统监控告警缓存已重置");
        response.put("success", true);
        
        return ResponseEntity.ok(response);
    }

    /**
     * 获取监控系统总体状态
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getMonitoringStatus() {
        Map<String, Object> status = new HashMap<>();
        
        // 告警统计
        status.put("alerts", alertManager.getAlertStatistics());
        
        // 活跃任务
        Map<String, Object> activeTasksInfo = taskExecutionMonitor.getActiveTasksInfo();
        status.put("activeTasks", activeTasksInfo.size());
        
        // 系统资源
        status.put("systemResources", systemMonitorAlertTrigger.getSystemResourceStatus());
        
        // 总体状态
        status.put("overallStatus", "HEALTHY");
        status.put("timestamp", java.time.LocalDateTime.now());
        
        return ResponseEntity.ok(status);
    }

    /**
     * 发送自定义告警
     */
    @PostMapping("/alerts/custom")
    public ResponseEntity<Map<String, Object>> sendCustomAlert(
            @RequestParam String level,
            @RequestParam String title,
            @RequestParam String message,
            @RequestBody(required = false) Map<String, Object> context) {
        
        try {
            AlertManager.AlertLevel alertLevel = AlertManager.AlertLevel.valueOf(level.toUpperCase());
            alertManager.sendAlert(alertLevel, title, message, context);
            
            Map<String, Object> response = new HashMap<>();
            response.put("message", "自定义告警已发送");
            response.put("alertLevel", alertLevel.name());
            response.put("title", title);
            response.put("success", true);
            
            return ResponseEntity.ok(response);
            
        } catch (IllegalArgumentException e) {
            Map<String, Object> response = new HashMap<>();
            response.put("error", "无效的告警级别: " + level);
            response.put("validLevels", AlertManager.AlertLevel.values());
            response.put("success", false);
            
            return ResponseEntity.badRequest().body(response);
        }
    }

    /**
     * 健康检查端点
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> healthCheck() {
        Map<String, Object> health = new HashMap<>();
        health.put("status", "UP");
        health.put("monitoring", "ENABLED");
        health.put("timestamp", java.time.LocalDateTime.now());
        
        return ResponseEntity.ok(health);
    }
}