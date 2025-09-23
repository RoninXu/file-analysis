package com.ronin.monitoring;

import com.ronin.mapper.TaskProgressMapper;
import com.ronin.model.TaskProgress;
import com.ronin.service.InstanceCoordinationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 任务执行监控器
 * 监控任务执行状态、性能指标和异常情况
 */
@Component
public class TaskExecutionMonitor {

    private static final Logger log = LoggerFactory.getLogger(TaskExecutionMonitor.class);

    @Autowired
    private TaskProgressMapper taskProgressMapper;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    @Autowired
    private MeterRegistry meterRegistry;

    // 任务执行追踪
    private final Map<String, TaskExecutionInfo> activeTasksInfo = new ConcurrentHashMap<>();
    private final AtomicInteger totalActiveTasks = new AtomicInteger(0);
    private final AtomicLong totalCompletedTasks = new AtomicLong(0);
    private final AtomicLong totalFailedTasks = new AtomicLong(0);
    private final AtomicInteger stuckTasks = new AtomicInteger(0);

    /**
     * 任务执行信息内部类
     */
    private static class TaskExecutionInfo {
        private final String taskId;
        private final String taskType;
        private final LocalDateTime startTime;
        private final Timer.Sample timerSample;
        private LocalDateTime lastUpdateTime;
        private int processedRecords;
        private int totalRecords;
        private String instanceId;

        public TaskExecutionInfo(String taskId, String taskType, Timer.Sample timerSample) {
            this.taskId = taskId;
            this.taskType = taskType;
            this.startTime = LocalDateTime.now();
            this.lastUpdateTime = LocalDateTime.now();
            this.timerSample = timerSample;
            this.processedRecords = 0;
            this.totalRecords = 0;
        }

        // Getters and setters
        public String getTaskId() { return taskId; }
        public String getTaskType() { return taskType; }
        public LocalDateTime getStartTime() { return startTime; }
        public Timer.Sample getTimerSample() { return timerSample; }
        public LocalDateTime getLastUpdateTime() { return lastUpdateTime; }
        public void setLastUpdateTime(LocalDateTime lastUpdateTime) { this.lastUpdateTime = lastUpdateTime; }
        public int getProcessedRecords() { return processedRecords; }
        public void setProcessedRecords(int processedRecords) { this.processedRecords = processedRecords; }
        public int getTotalRecords() { return totalRecords; }
        public void setTotalRecords(int totalRecords) { this.totalRecords = totalRecords; }
        public String getInstanceId() { return instanceId; }
        public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

        public Duration getDuration() {
            return Duration.between(startTime, LocalDateTime.now());
        }

        public double getProgressPercentage() {
            return totalRecords > 0 ? (double) processedRecords / totalRecords * 100.0 : 0.0;
        }
    }

    /**
     * 开始监控任务
     */
    public void startTaskMonitoring(String taskId, TaskProgress.TaskType taskType) {
        try {
            Timer.Sample timerSample = Timer.start(meterRegistry);
            TaskExecutionInfo taskInfo = new TaskExecutionInfo(taskId, taskType.name(), timerSample);
            taskInfo.setInstanceId(instanceCoordinationService.getInstanceId());
            
            activeTasksInfo.put(taskId, taskInfo);
            totalActiveTasks.incrementAndGet();

            // 记录任务开始事件
            meterRegistry.counter("task.started.total", 
                Tags.of("task_type", taskType.name(), "instance", taskInfo.getInstanceId()))
                .increment();

            log.info("开始监控任务: taskId={}, taskType={}, instanceId={}", 
                    taskId, taskType, taskInfo.getInstanceId());

        } catch (Exception e) {
            log.error("开始任务监控失败: taskId={}", taskId, e);
        }
    }

    /**
     * 更新任务进度
     */
    public void updateTaskProgress(String taskId, int processedRecords, int totalRecords) {
        TaskExecutionInfo taskInfo = activeTasksInfo.get(taskId);
        if (taskInfo != null) {
            taskInfo.setProcessedRecords(processedRecords);
            taskInfo.setTotalRecords(totalRecords);
            taskInfo.setLastUpdateTime(LocalDateTime.now());

            // 更新进度指标
            double progressPercentage = taskInfo.getProgressPercentage();
            meterRegistry.gauge("task.progress.percentage", 
                Tags.of("task_id", taskId, "task_type", taskInfo.getTaskType()), 
                progressPercentage);

            // 计算处理速率 (记录/秒)
            Duration duration = taskInfo.getDuration();
            double recordsPerSecond = duration.getSeconds() > 0 ? 
                (double) processedRecords / duration.getSeconds() : 0.0;
            
            meterRegistry.gauge("task.processing.rate", 
                Tags.of("task_id", taskId, "task_type", taskInfo.getTaskType()), 
                recordsPerSecond);

            log.debug("更新任务进度: taskId={}, progress={}%, rate={} records/sec", 
                    taskId, String.format("%.2f", progressPercentage), String.format("%.2f", recordsPerSecond));
        }
    }

    /**
     * 任务完成
     */
    public void completeTask(String taskId, boolean success, String errorMessage) {
        TaskExecutionInfo taskInfo = activeTasksInfo.remove(taskId);
        if (taskInfo != null) {
            totalActiveTasks.decrementAndGet();

            // 停止计时器
            Duration duration = Duration.between(taskInfo.getStartTime(), LocalDateTime.now());
            taskInfo.getTimerSample().stop(Timer.builder("task.execution.duration")
                .tags("task_type", taskInfo.getTaskType(), 
                      "success", String.valueOf(success),
                      "instance", taskInfo.getInstanceId())
                .register(meterRegistry));

            if (success) {
                totalCompletedTasks.incrementAndGet();
                meterRegistry.counter("task.completed.total", 
                    Tags.of("task_type", taskInfo.getTaskType(), "instance", taskInfo.getInstanceId()))
                    .increment();

                log.info("任务完成: taskId={}, duration={}ms, records={}", 
                        taskId, duration.toMillis(), taskInfo.getProcessedRecords());
            } else {
                totalFailedTasks.incrementAndGet();
                meterRegistry.counter("task.failed.total", 
                    Tags.of("task_type", taskInfo.getTaskType(), 
                           "instance", taskInfo.getInstanceId(),
                           "error_type", categorizeError(errorMessage)))
                    .increment();

                log.error("任务失败: taskId={}, duration={}ms, error={}", 
                         taskId, duration.toMillis(), errorMessage);
            }

            // 记录任务执行统计
            recordTaskExecutionStats(taskInfo, success);
        }
    }

    /**
     * 定期检查任务状态 - 每分钟执行
     */
    @Scheduled(fixedRate = 60000)
    public void monitorTaskExecution() {
        try {
            log.debug("开始检查任务执行状态");

            // 检查卡住的任务
            checkStuckTasks();

            // 检查长时间运行的任务
            checkLongRunningTasks();

            // 同步数据库中的任务状态
            synchronizeTaskStatus();

            // 更新监控指标
            updateMonitoringMetrics();

            log.debug("任务执行状态检查完成");

        } catch (Exception e) {
            log.error("监控任务执行失败", e);
        }
    }

    /**
     * 检查卡住的任务
     */
    private void checkStuckTasks() {
        LocalDateTime stuckThreshold = LocalDateTime.now().minusMinutes(10); // 10分钟无更新视为卡住
        int stuckCount = 0;

        for (TaskExecutionInfo taskInfo : activeTasksInfo.values()) {
            if (taskInfo.getLastUpdateTime().isBefore(stuckThreshold)) {
                stuckCount++;
                
                // 记录卡住的任务
                meterRegistry.counter("task.stuck.total", 
                    Tags.of("task_type", taskInfo.getTaskType(), 
                           "instance", taskInfo.getInstanceId()))
                    .increment();

                log.warn("检测到卡住的任务: taskId={}, lastUpdate={}, duration={}min", 
                        taskInfo.getTaskId(), 
                        taskInfo.getLastUpdateTime(),
                        taskInfo.getDuration().toMinutes());
            }
        }

        stuckTasks.set(stuckCount);
    }

    /**
     * 检查长时间运行的任务
     */
    private void checkLongRunningTasks() {
        LocalDateTime longRunningThreshold = LocalDateTime.now().minusHours(2); // 2小时以上

        for (TaskExecutionInfo taskInfo : activeTasksInfo.values()) {
            if (taskInfo.getStartTime().isBefore(longRunningThreshold)) {
                
                // 记录长时间运行的任务
                meterRegistry.counter("task.long.running.total", 
                    Tags.of("task_type", taskInfo.getTaskType(),
                           "instance", taskInfo.getInstanceId()))
                    .increment();

                log.warn("检测到长时间运行任务: taskId={}, duration={}min, progress={}%", 
                        taskInfo.getTaskId(), 
                        taskInfo.getDuration().toMinutes(),
                        String.format("%.2f", taskInfo.getProgressPercentage()));
            }
        }
    }

    /**
     * 同步数据库中的任务状态
     */
    private void synchronizeTaskStatus() {
        try {
            // 获取数据库中的运行中任务
            List<TaskProgress> runningTasks = taskProgressMapper.findByStatus(TaskProgress.TaskStatus.RUNNING);
            
            for (TaskProgress task : runningTasks) {
                TaskExecutionInfo taskInfo = activeTasksInfo.get(task.getTaskId());
                if (taskInfo == null) {
                    // 数据库中有运行任务，但内存中没有，可能是重启后的情况
                    log.warn("发现数据库中的运行任务在内存中不存在: taskId={}", task.getTaskId());
                    
                    // 检查任务是否真的还在运行
                    if (isTaskReallyStuck(task)) {
                        // 标记为失败
                        taskProgressMapper.updateStatus(task.getTaskId(), TaskProgress.TaskStatus.FAILED);
                        log.warn("将卡住的任务标记为失败: taskId={}", task.getTaskId());
                    }
                } else {
                    // 更新任务信息
                    taskInfo.setProcessedRecords(task.getProcessedRecords());
                    taskInfo.setTotalRecords(task.getTotalRecords());
                }
            }

        } catch (Exception e) {
            log.error("同步任务状态失败", e);
        }
    }

    /**
     * 更新监控指标
     */
    private void updateMonitoringMetrics() {
        // 更新活跃任务数
        meterRegistry.gauge("task.active.count", totalActiveTasks.get());
        
        // 更新卡住任务数
        meterRegistry.gauge("task.stuck.count", stuckTasks.get());
        
        // 更新总完成任务数
        meterRegistry.gauge("task.completed.total", totalCompletedTasks.get());
        
        // 更新总失败任务数
        meterRegistry.gauge("task.failed.total", totalFailedTasks.get());
        
        // 计算任务成功率
        long total = totalCompletedTasks.get() + totalFailedTasks.get();
        double successRate = total > 0 ? (double) totalCompletedTasks.get() / total * 100.0 : 0.0;
        meterRegistry.gauge("task.success.rate", successRate);

        // 按任务类型统计
        Map<String, Long> taskTypeCount = new ConcurrentHashMap<>();
        for (TaskExecutionInfo taskInfo : activeTasksInfo.values()) {
            taskTypeCount.merge(taskInfo.getTaskType(), 1L, Long::sum);
        }
        
        for (Map.Entry<String, Long> entry : taskTypeCount.entrySet()) {
            meterRegistry.gauge("task.active.by.type", 
                Tags.of("task_type", entry.getKey()), 
                entry.getValue());
        }
    }

    /**
     * 记录任务执行统计
     */
    private void recordTaskExecutionStats(TaskExecutionInfo taskInfo, boolean success) {
        Duration duration = taskInfo.getDuration();
        
        // 记录执行时间分布
        meterRegistry.timer("task.execution.time.distribution", 
            Tags.of("task_type", taskInfo.getTaskType(), "success", String.valueOf(success)))
            .record(duration);

        // 记录处理记录数分布
        meterRegistry.summary("task.processed.records.distribution", 
            Tags.of("task_type", taskInfo.getTaskType()))
            .record(taskInfo.getProcessedRecords());

        // 记录处理效率 (记录数/分钟)
        double recordsPerMinute = duration.toMinutes() > 0 ? 
            (double) taskInfo.getProcessedRecords() / duration.toMinutes() : 0.0;
        meterRegistry.summary("task.efficiency.records.per.minute", 
            Tags.of("task_type", taskInfo.getTaskType()))
            .record(recordsPerMinute);
    }

    /**
     * 判断任务是否真的卡住了
     */
    private boolean isTaskReallyStuck(TaskProgress task) {
        if (task.getUpdatedTime() == null) {
            return false;
        }
        
        // 如果超过1小时没有更新，认为是卡住了
        return Duration.between(task.getUpdatedTime(), LocalDateTime.now()).toHours() >= 1;
    }

    /**
     * 错误分类
     */
    private String categorizeError(String errorMessage) {
        if (errorMessage == null) {
            return "unknown";
        }
        
        String lowerError = errorMessage.toLowerCase();
        if (lowerError.contains("timeout") || lowerError.contains("超时")) {
            return "timeout";
        } else if (lowerError.contains("memory") || lowerError.contains("内存")) {
            return "memory";
        } else if (lowerError.contains("connection") || lowerError.contains("连接")) {
            return "connection";
        } else if (lowerError.contains("dependency") || lowerError.contains("依赖")) {
            return "dependency";
        } else if (lowerError.contains("parsing") || lowerError.contains("解析")) {
            return "parsing";
        } else {
            return "business";
        }
    }

    // ========================= 公共方法 =========================

    /**
     * 获取当前活跃任务信息
     */
    public Map<String, Object> getActiveTasksInfo() {
        Map<String, Object> info = new ConcurrentHashMap<>();
        
        for (Map.Entry<String, TaskExecutionInfo> entry : activeTasksInfo.entrySet()) {
            TaskExecutionInfo taskInfo = entry.getValue();
            Map<String, Object> taskDetail = new ConcurrentHashMap<>();
            taskDetail.put("taskId", taskInfo.getTaskId());
            taskDetail.put("taskType", taskInfo.getTaskType());
            taskDetail.put("startTime", taskInfo.getStartTime());
            taskDetail.put("duration", taskInfo.getDuration().toMinutes());
            taskDetail.put("progress", taskInfo.getProgressPercentage());
            taskDetail.put("processedRecords", taskInfo.getProcessedRecords());
            taskDetail.put("totalRecords", taskInfo.getTotalRecords());
            taskDetail.put("instanceId", taskInfo.getInstanceId());
            
            info.put(entry.getKey(), taskDetail);
        }
        
        return info;
    }

    /**
     * 强制停止任务监控
     */
    public void forceStopTaskMonitoring(String taskId, String reason) {
        TaskExecutionInfo taskInfo = activeTasksInfo.remove(taskId);
        if (taskInfo != null) {
            totalActiveTasks.decrementAndGet();
            
            meterRegistry.counter("task.force.stopped.total", 
                Tags.of("task_type", taskInfo.getTaskType(), "reason", reason))
                .increment();
            
            log.warn("强制停止任务监控: taskId={}, reason={}", taskId, reason);
        }
    }

    /**
     * 重置监控统计
     */
    public void resetMonitoringStats() {
        totalCompletedTasks.set(0);
        totalFailedTasks.set(0);
        stuckTasks.set(0);
        log.info("重置任务监控统计");
    }
}