package com.ronin.monitoring;

import com.ronin.mapper.FileUploadMapper;
import com.ronin.mapper.TaskProgressMapper;
import com.ronin.model.TaskProgress;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 业务指标收集器
 * 定期收集和更新业务相关的监控指标
 */
@Component
public class BusinessMetricsCollector {

    private static final Logger log = LoggerFactory.getLogger(BusinessMetricsCollector.class);

    @Autowired
    private FileUploadMapper fileUploadMapper;

    @Autowired
    private TaskProgressMapper taskProgressMapper;

    @Autowired
    private MeterRegistry meterRegistry;

    // 业务指标缓存
    private final AtomicLong totalUploadedFiles = new AtomicLong(0);
    private final AtomicLong totalProcessedFiles = new AtomicLong(0);
    private final AtomicLong totalFailedFiles = new AtomicLong(0);
    private final AtomicInteger activeTasks = new AtomicInteger(0);
    private final AtomicInteger pendingTasks = new AtomicInteger(0);
    private final AtomicLong totalProcessedRecords = new AtomicLong(0);
    private final AtomicLong totalFailedRecords = new AtomicLong(0);

    /**
     * 初始化业务指标
     */
    public void initializeMetrics() {
        // 文件相关指标
        Gauge.builder("business.files.uploaded.total")
                .description("Total number of uploaded files")
                .register(meterRegistry, totalUploadedFiles, AtomicLong::get);

        Gauge.builder("business.files.processed.total")
                .description("Total number of processed files")
                .register(meterRegistry, totalProcessedFiles, AtomicLong::get);

        Gauge.builder("business.files.failed.total")
                .description("Total number of failed files")
                .register(meterRegistry, totalFailedFiles, AtomicLong::get);

        // 任务相关指标
        Gauge.builder("business.tasks.active")
                .description("Number of active tasks")
                .register(meterRegistry, activeTasks, AtomicInteger::get);

        Gauge.builder("business.tasks.pending")
                .description("Number of pending tasks")
                .register(meterRegistry, pendingTasks, AtomicInteger::get);

        // 数据记录相关指标
        Gauge.builder("business.records.processed.total")
                .description("Total number of processed records")
                .register(meterRegistry, totalProcessedRecords, AtomicLong::get);

        Gauge.builder("business.records.failed.total")
                .description("Total number of failed records")
                .register(meterRegistry, totalFailedRecords, AtomicLong::get);

        // 业务成功率指标
        Gauge.builder("business.file.success.rate")
                .description("File processing success rate")
                .register(meterRegistry, this, this::calculateFileSuccessRate);

        Gauge.builder("business.record.success.rate")
                .description("Record processing success rate")
                .register(meterRegistry, this, this::calculateRecordSuccessRate);

        // 平均处理时间指标
        Gauge.builder("business.file.avg.processing.time")
                .description("Average file processing time in minutes")
                .register(meterRegistry, this, this::calculateAverageProcessingTime);

        log.info("业务指标初始化完成");
    }

    /**
     * 每分钟更新业务指标
     */
    @Scheduled(fixedRate = 60000) // 每分钟执行
    public void collectBusinessMetrics() {
        try {
            log.debug("开始收集业务指标");

            // 更新文件统计
            updateFileMetrics();

            // 更新任务统计
            updateTaskMetrics();

            // 更新记录统计
            updateRecordMetrics();

            // 计算业务KPI
            updateBusinessKPIs();

            log.debug("业务指标收集完成");

        } catch (Exception e) {
            log.error("收集业务指标失败", e);
        }
    }

    /**
     * 每5分钟计算详细业务指标
     */
    @Scheduled(fixedRate = 5 * 60000) // 每5分钟执行
    public void collectDetailedMetrics() {
        try {
            log.debug("开始收集详细业务指标");

            // 按文件类型统计
            collectFileTypeMetrics();

            // 按时间段统计
            collectTimeBasedMetrics();

            // 按任务类型统计
            collectTaskTypeMetrics();

            // 计算处理能力指标
            collectThroughputMetrics();

            log.debug("详细业务指标收集完成");

        } catch (Exception e) {
            log.error("收集详细业务指标失败", e);
        }
    }

    /**
     * 更新文件相关指标
     */
    private void updateFileMetrics() {
        try {
            // 获取文件统计数据
            long uploadedCount = fileUploadMapper.countByStatus("COMPLETED");
            long processedCount = taskProgressMapper.countCompletedTasks();
            long failedCount = taskProgressMapper.countFailedTasks();

            // 更新指标值
            totalUploadedFiles.set(uploadedCount);
            totalProcessedFiles.set(processedCount);
            totalFailedFiles.set(failedCount);

            log.debug("文件指标更新: uploaded={}, processed={}, failed={}", 
                     uploadedCount, processedCount, failedCount);

        } catch (Exception e) {
            log.error("更新文件指标失败", e);
        }
    }

    /**
     * 更新任务相关指标
     */
    private void updateTaskMetrics() {
        try {
            // 获取任务统计数据
            int activeCount = taskProgressMapper.countByStatus(TaskProgress.TaskStatus.RUNNING);
            int pendingCount = taskProgressMapper.countByStatus(TaskProgress.TaskStatus.PENDING);

            // 更新指标值
            activeTasks.set(activeCount);
            pendingTasks.set(pendingCount);

            log.debug("任务指标更新: active={}, pending={}", activeCount, pendingCount);

        } catch (Exception e) {
            log.error("更新任务指标失败", e);
        }
    }

    /**
     * 更新记录相关指标
     */
    private void updateRecordMetrics() {
        try {
            // 获取记录统计数据
            long processedRecords = taskProgressMapper.sumSuccessRecords();
            long failedRecords = taskProgressMapper.sumFailedRecords();

            // 更新指标值
            totalProcessedRecords.set(processedRecords);
            totalFailedRecords.set(failedRecords);

            log.debug("记录指标更新: processed={}, failed={}", processedRecords, failedRecords);

        } catch (Exception e) {
            log.error("更新记录指标失败", e);
        }
    }

    /**
     * 更新业务KPI指标
     */
    private void updateBusinessKPIs() {
        try {
            // 文件处理成功率
            double fileSuccessRate = calculateFileSuccessRate();
            meterRegistry.gauge("business.kpi.file.success.rate", fileSuccessRate);

            // 记录处理成功率
            double recordSuccessRate = calculateRecordSuccessRate();
            meterRegistry.gauge("business.kpi.record.success.rate", recordSuccessRate);

            // 平均处理时间
            double avgProcessingTime = calculateAverageProcessingTime();
            meterRegistry.gauge("business.kpi.avg.processing.time", avgProcessingTime);

            // 系统吞吐量 (每分钟处理的记录数)
            double throughput = calculateThroughput();
            meterRegistry.gauge("business.kpi.throughput.records.per.minute", throughput);

            log.debug("业务KPI更新: fileSuccess={}, recordSuccess={}, avgTime={}, throughput={}", 
                     fileSuccessRate, recordSuccessRate, avgProcessingTime, throughput);

        } catch (Exception e) {
            log.error("更新业务KPI失败", e);
        }
    }

    /**
     * 按文件类型收集指标
     */
    private void collectFileTypeMetrics() {
        try {
            // 这里可以扩展统计不同文件类型的处理情况
            String[] fileTypes = {"xlsx", "xls", "csv"};
            
            for (String fileType : fileTypes) {
                long count = fileUploadMapper.countByFileType(fileType);
                meterRegistry.gauge("business.files.by.type", 
                                  Tags.of("file_type", fileType), count);
            }

        } catch (Exception e) {
            log.error("按文件类型收集指标失败", e);
        }
    }

    /**
     * 按时间段收集指标
     */
    private void collectTimeBasedMetrics() {
        try {
            LocalDateTime now = LocalDateTime.now();
            
            // 最近1小时的统计
            LocalDateTime oneHourAgo = now.minusHours(1);
            long filesLastHour = fileUploadMapper.countByTimeRange(oneHourAgo, now);
            meterRegistry.gauge("business.files.last.hour", filesLastHour);

            // 最近24小时的统计  
            LocalDateTime oneDayAgo = now.minusDays(1);
            long filesLastDay = fileUploadMapper.countByTimeRange(oneDayAgo, now);
            meterRegistry.gauge("business.files.last.day", filesLastDay);

            // 今日统计
            LocalDateTime todayStart = now.toLocalDate().atStartOfDay();
            long filesToday = fileUploadMapper.countByTimeRange(todayStart, now);
            meterRegistry.gauge("business.files.today", filesToday);

        } catch (Exception e) {
            log.error("按时间段收集指标失败", e);
        }
    }

    /**
     * 按任务类型收集指标
     */
    private void collectTaskTypeMetrics() {
        try {
            for (TaskProgress.TaskType taskType : TaskProgress.TaskType.values()) {
                long count = taskProgressMapper.countByTaskType(taskType);
                meterRegistry.gauge("business.tasks.by.type", 
                                  Tags.of("task_type", taskType.name()), count);
            }

        } catch (Exception e) {
            log.error("按任务类型收集指标失败", e);
        }
    }

    /**
     * 收集吞吐量指标
     */
    private void collectThroughputMetrics() {
        try {
            LocalDateTime now = LocalDateTime.now();
            
            // 最近5分钟的处理量
            LocalDateTime fiveMinutesAgo = now.minusMinutes(5);
            long recentRecords = taskProgressMapper.sumProcessedRecordsByTimeRange(fiveMinutesAgo, now);
            double recentThroughput = recentRecords / 5.0; // 每分钟处理数
            meterRegistry.gauge("business.throughput.recent.records.per.minute", recentThroughput);

            // 最近1小时的平均处理量
            LocalDateTime oneHourAgo = now.minusHours(1);
            long hourlyRecords = taskProgressMapper.sumProcessedRecordsByTimeRange(oneHourAgo, now);
            double hourlyThroughput = hourlyRecords / 60.0; // 每分钟处理数
            meterRegistry.gauge("business.throughput.hourly.records.per.minute", hourlyThroughput);

        } catch (Exception e) {
            log.error("收集吞吐量指标失败", e);
        }
    }

    // ========================= 计算方法 =========================

    /**
     * 计算文件处理成功率
     */
    private double calculateFileSuccessRate() {
        long processed = totalProcessedFiles.get();
        long failed = totalFailedFiles.get();
        long total = processed + failed;
        
        if (total == 0) {
            return 0.0;
        }
        
        return (double) processed / total * 100.0;
    }

    /**
     * 计算记录处理成功率
     */
    private double calculateRecordSuccessRate() {
        long processed = totalProcessedRecords.get();
        long failed = totalFailedRecords.get();
        long total = processed + failed;
        
        if (total == 0) {
            return 0.0;
        }
        
        return (double) processed / total * 100.0;
    }

    /**
     * 计算平均处理时间(分钟)
     */
    private double calculateAverageProcessingTime() {
        try {
            Double avgTimeMinutes = taskProgressMapper.calculateAverageProcessingTime();
            return avgTimeMinutes != null ? avgTimeMinutes : 0.0;
        } catch (Exception e) {
            log.error("计算平均处理时间失败", e);
            return 0.0;
        }
    }

    /**
     * 计算系统吞吐量(每分钟处理记录数)
     */
    private double calculateThroughput() {
        try {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime oneHourAgo = now.minusHours(1);
            
            long recordsInLastHour = taskProgressMapper.sumProcessedRecordsByTimeRange(oneHourAgo, now);
            return recordsInLastHour / 60.0; // 每分钟处理记录数
            
        } catch (Exception e) {
            log.error("计算系统吞吐量失败", e);
            return 0.0;
        }
    }

    // ========================= 公共方法 =========================

    /**
     * 手动触发指标收集
     */
    public void triggerMetricsCollection() {
        log.info("手动触发业务指标收集");
        collectBusinessMetrics();
        collectDetailedMetrics();
    }

    /**
     * 重置指标缓存
     */
    public void resetMetrics() {
        log.info("重置业务指标缓存");
        totalUploadedFiles.set(0);
        totalProcessedFiles.set(0);
        totalFailedFiles.set(0);
        activeTasks.set(0);
        pendingTasks.set(0);
        totalProcessedRecords.set(0);
        totalFailedRecords.set(0);
    }
}