package com.ronin.alert;

import com.ronin.service.InstanceCoordinationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 系统监控告警触发器
 * 定期检查系统资源使用情况，触发告警
 */
@Component
public class SystemMonitorAlertTrigger {

    private static final Logger log = LoggerFactory.getLogger(SystemMonitorAlertTrigger.class);

    @Autowired
    private AlertManager alertManager;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    private final MBeanServer mBeanServer = ManagementFactory.getPlatformMBeanServer();

    // 配置参数
    @Value("${alert.system.memory.threshold:85.0}")
    private double memoryThreshold;

    @Value("${alert.system.disk.threshold:90.0}")
    private double diskThreshold;

    @Value("${alert.system.cpu.threshold:80.0}")
    private double cpuThreshold;

    @Value("${alert.system.threads.threshold:1000}")
    private int threadsThreshold;

    // 上次告警时间缓存（防止频繁告警）
    private LocalDateTime lastMemoryAlert = null;
    private LocalDateTime lastDiskAlert = null;
    private LocalDateTime lastCpuAlert = null;
    private LocalDateTime lastThreadsAlert = null;

    /**
     * 每分钟检查一次系统资源
     */
    @Scheduled(fixedRate = 60000, initialDelay = 30000)
    public void checkSystemResources() {
        // 只有leader实例执行监控
        if (!instanceCoordinationService.isLeader()) {
            return;
        }

        try {
            log.debug("开始系统资源监控检查");

            // 检查内存使用率
            checkMemoryUsage();

            // 检查磁盘使用率
            checkDiskUsage();

            // 检查CPU使用率
            checkCpuUsage();

            // 检查线程数量
            checkThreadCount();

            log.debug("系统资源监控检查完成");

        } catch (Exception e) {
            log.error("系统资源监控检查失败", e);
            
            Map<String, Object> context = new HashMap<>();
            context.put("component", "SystemMonitor");
            context.put("error", e.getMessage());
            
            alertManager.sendAlert(AlertManager.AlertLevel.MEDIUM, 
                                 "系统监控检查异常", 
                                 "系统资源监控检查过程中发生异常", 
                                 context);
        }
    }

    /**
     * 检查内存使用率
     */
    private void checkMemoryUsage() {
        Runtime runtime = Runtime.getRuntime();
        long maxMemory = runtime.maxMemory();
        long totalMemory = runtime.totalMemory();
        long freeMemory = runtime.freeMemory();
        long usedMemory = totalMemory - freeMemory;
        
        double usagePercentage = (double) usedMemory / maxMemory * 100.0;
        
        if (usagePercentage > memoryThreshold) {
            // 避免5分钟内重复告警
            if (lastMemoryAlert == null || lastMemoryAlert.plusMinutes(5).isBefore(LocalDateTime.now())) {
                Map<String, Object> context = new HashMap<>();
                context.put("currentUsage", String.format("%.2f%%", usagePercentage));
                context.put("threshold", String.format("%.2f%%", memoryThreshold));
                context.put("maxMemory", formatBytes(maxMemory));
                context.put("usedMemory", formatBytes(usedMemory));
                context.put("freeMemory", formatBytes(freeMemory));
                
                AlertManager.AlertLevel level = usagePercentage > 95.0 ? 
                    AlertManager.AlertLevel.CRITICAL : AlertManager.AlertLevel.HIGH;
                
                alertManager.sendResourceAlert("内存", usagePercentage, memoryThreshold);
                lastMemoryAlert = LocalDateTime.now();
                
                log.warn("内存使用率告警: 当前{}%，阈值{}%", 
                        String.format("%.2f", usagePercentage), 
                        String.format("%.2f", memoryThreshold));
            }
        }
    }

    /**
     * 检查磁盘使用率
     */
    private void checkDiskUsage() {
        try {
            java.io.File root = new java.io.File("/");
            long totalSpace = root.getTotalSpace();
            long freeSpace = root.getFreeSpace();
            long usedSpace = totalSpace - freeSpace;
            
            double usagePercentage = (double) usedSpace / totalSpace * 100.0;
            
            if (usagePercentage > diskThreshold) {
                if (lastDiskAlert == null || lastDiskAlert.plusMinutes(10).isBefore(LocalDateTime.now())) {
                    Map<String, Object> context = new HashMap<>();
                    context.put("currentUsage", String.format("%.2f%%", usagePercentage));
                    context.put("threshold", String.format("%.2f%%", diskThreshold));
                    context.put("totalSpace", formatBytes(totalSpace));
                    context.put("usedSpace", formatBytes(usedSpace));
                    context.put("freeSpace", formatBytes(freeSpace));
                    
                    AlertManager.AlertLevel level = usagePercentage > 95.0 ? 
                        AlertManager.AlertLevel.CRITICAL : AlertManager.AlertLevel.HIGH;
                    
                    alertManager.sendResourceAlert("磁盘", usagePercentage, diskThreshold);
                    lastDiskAlert = LocalDateTime.now();
                    
                    log.warn("磁盘使用率告警: 当前{}%，阈值{}%", 
                            String.format("%.2f", usagePercentage), 
                            String.format("%.2f", diskThreshold));
                }
            }
            
        } catch (Exception e) {
            log.error("检查磁盘使用率失败", e);
        }
    }

    /**
     * 检查CPU使用率
     */
    private void checkCpuUsage() {
        try {
            double cpuUsage = ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
            int availableProcessors = Runtime.getRuntime().availableProcessors();
            
            // 将负载转换为百分比（负载/核心数 * 100）
            double cpuPercentage = (cpuUsage / availableProcessors) * 100.0;
            
            if (cpuUsage > 0 && cpuPercentage > cpuThreshold) {
                if (lastCpuAlert == null || lastCpuAlert.plusMinutes(5).isBefore(LocalDateTime.now())) {
                    Map<String, Object> context = new HashMap<>();
                    context.put("currentUsage", String.format("%.2f%%", cpuPercentage));
                    context.put("threshold", String.format("%.2f%%", cpuThreshold));
                    context.put("loadAverage", String.format("%.2f", cpuUsage));
                    context.put("availableProcessors", availableProcessors);
                    
                    AlertManager.AlertLevel level = cpuPercentage > 95.0 ? 
                        AlertManager.AlertLevel.CRITICAL : AlertManager.AlertLevel.HIGH;
                    
                    alertManager.sendResourceAlert("CPU", cpuPercentage, cpuThreshold);
                    lastCpuAlert = LocalDateTime.now();
                    
                    log.warn("CPU使用率告警: 当前{}%，阈值{}%，负载{}", 
                            String.format("%.2f", cpuPercentage), 
                            String.format("%.2f", cpuThreshold),
                            String.format("%.2f", cpuUsage));
                }
            }
            
        } catch (Exception e) {
            log.error("检查CPU使用率失败", e);
        }
    }

    /**
     * 检查线程数量
     */
    private void checkThreadCount() {
        try {
            int activeThreads = Thread.activeCount();
            
            if (activeThreads > threadsThreshold) {
                if (lastThreadsAlert == null || lastThreadsAlert.plusMinutes(5).isBefore(LocalDateTime.now())) {
                    Map<String, Object> context = new HashMap<>();
                    context.put("currentThreads", activeThreads);
                    context.put("threshold", threadsThreshold);
                    
                    // 获取线程状态统计
                    Map<Thread.State, Integer> threadStates = getThreadStateStatistics();
                    context.put("threadStates", threadStates);
                    
                    AlertManager.AlertLevel level = activeThreads > threadsThreshold * 1.5 ? 
                        AlertManager.AlertLevel.HIGH : AlertManager.AlertLevel.MEDIUM;
                    
                    alertManager.sendAlert(level, "线程数量告警", 
                                         String.format("活跃线程数%d超过阈值%d", activeThreads, threadsThreshold), 
                                         context);
                    lastThreadsAlert = LocalDateTime.now();
                    
                    log.warn("线程数量告警: 当前{}个，阈值{}个", activeThreads, threadsThreshold);
                }
            }
            
        } catch (Exception e) {
            log.error("检查线程数量失败", e);
        }
    }

    /**
     * 获取线程状态统计
     */
    private Map<Thread.State, Integer> getThreadStateStatistics() {
        Map<Thread.State, Integer> threadStates = new HashMap<>();
        
        ThreadGroup rootGroup = Thread.currentThread().getThreadGroup();
        while (rootGroup.getParent() != null) {
            rootGroup = rootGroup.getParent();
        }
        
        int activeCount = rootGroup.activeCount();
        Thread[] threads = new Thread[activeCount * 2];
        int actualCount = rootGroup.enumerate(threads, true);
        
        for (int i = 0; i < actualCount; i++) {
            if (threads[i] != null) {
                Thread.State state = threads[i].getState();
                threadStates.merge(state, 1, Integer::sum);
            }
        }
        
        return threadStates;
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
     * 手动触发系统资源检查
     */
    public void triggerSystemCheck() {
        log.info("手动触发系统资源检查");
        checkSystemResources();
    }

    /**
     * 重置告警时间缓存
     */
    public void resetAlertCache() {
        lastMemoryAlert = null;
        lastDiskAlert = null;
        lastCpuAlert = null;
        lastThreadsAlert = null;
        log.info("系统监控告警缓存已重置");
    }

    /**
     * 获取当前系统资源状态
     */
    public Map<String, Object> getSystemResourceStatus() {
        Map<String, Object> status = new HashMap<>();
        
        try {
            // 内存状态
            Runtime runtime = Runtime.getRuntime();
            long maxMemory = runtime.maxMemory();
            long usedMemory = runtime.totalMemory() - runtime.freeMemory();
            double memoryUsage = (double) usedMemory / maxMemory * 100.0;
            
            Map<String, Object> memoryStatus = new HashMap<>();
            memoryStatus.put("usage", String.format("%.2f%%", memoryUsage));
            memoryStatus.put("threshold", String.format("%.2f%%", memoryThreshold));
            memoryStatus.put("alert", memoryUsage > memoryThreshold);
            status.put("memory", memoryStatus);
            
            // 磁盘状态
            java.io.File root = new java.io.File("/");
            long totalSpace = root.getTotalSpace();
            long usedSpace = totalSpace - root.getFreeSpace();
            double diskUsage = (double) usedSpace / totalSpace * 100.0;
            
            Map<String, Object> diskStatus = new HashMap<>();
            diskStatus.put("usage", String.format("%.2f%%", diskUsage));
            diskStatus.put("threshold", String.format("%.2f%%", diskThreshold));
            diskStatus.put("alert", diskUsage > diskThreshold);
            status.put("disk", diskStatus);
            
            // 线程状态
            int activeThreads = Thread.activeCount();
            Map<String, Object> threadStatus = new HashMap<>();
            threadStatus.put("count", activeThreads);
            threadStatus.put("threshold", threadsThreshold);
            threadStatus.put("alert", activeThreads > threadsThreshold);
            status.put("threads", threadStatus);
            
            status.put("timestamp", LocalDateTime.now());
            
        } catch (Exception e) {
            log.error("获取系统资源状态失败", e);
            status.put("error", e.getMessage());
        }
        
        return status;
    }
}