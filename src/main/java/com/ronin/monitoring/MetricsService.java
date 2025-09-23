package com.ronin.monitoring;

import io.micrometer.core.instrument.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 指标服务
 * 提供统一的指标记录接口
 */
@Service
public class MetricsService {

    private final MeterRegistry meterRegistry;
    private final PerformanceMetricsCollector performanceMetricsCollector;
    
    // 预定义的常用指标
    private final Counter fileUploadCounter;
    private final Counter fileParsingSuccessCounter;
    private final Counter fileParsingFailureCounter;
    private final Counter dataProcessingSuccessCounter;
    private final Counter dataProcessingFailureCounter;
    private final Timer fileProcessingTimer;
    private final Timer dataProcessingTimer;
    private final Timer databaseQueryTimer;
    private final Timer redisOperationTimer;

    @Autowired
    public MetricsService(MeterRegistry meterRegistry, 
                         PerformanceMetricsCollector performanceMetricsCollector) {
        this.meterRegistry = meterRegistry;
        this.performanceMetricsCollector = performanceMetricsCollector;
        
        // 初始化常用指标
        this.fileUploadCounter = Counter.builder("file.upload.total")
                .description("Total number of file uploads")
                .register(meterRegistry);
                
        this.fileParsingSuccessCounter = Counter.builder("file.parsing.success.total")
                .description("Total number of successful file parsing")
                .register(meterRegistry);
                
        this.fileParsingFailureCounter = Counter.builder("file.parsing.failure.total")
                .description("Total number of failed file parsing")
                .register(meterRegistry);
                
        this.dataProcessingSuccessCounter = Counter.builder("data.processing.success.total")
                .description("Total number of successful data processing")
                .register(meterRegistry);
                
        this.dataProcessingFailureCounter = Counter.builder("data.processing.failure.total")
                .description("Total number of failed data processing")
                .register(meterRegistry);
                
        this.fileProcessingTimer = Timer.builder("file.processing.duration")
                .description("File processing duration")
                .register(meterRegistry);
                
        this.dataProcessingTimer = Timer.builder("data.processing.duration")
                .description("Data record processing duration")
                .register(meterRegistry);
                
        this.databaseQueryTimer = Timer.builder("database.query.duration")
                .description("Database query duration")
                .register(meterRegistry);
                
        this.redisOperationTimer = Timer.builder("redis.operation.duration")
                .description("Redis operation duration")
                .register(meterRegistry);
    }

    // ========================= 文件上传相关指标 =========================

    /**
     * 记录文件上传事件
     */
    public void recordFileUpload(String fileType, long fileSize) {
        fileUploadCounter.increment(
                Tags.of(
                        "file_type", fileType,
                        "size_category", getSizeCategory(fileSize)
                )
        );
    }

    /**
     * 记录文件上传进度
     */
    public void recordFileUploadProgress(String uploadId, int completedChunks, int totalChunks) {
        double progress = (double) completedChunks / totalChunks;
        Gauge.builder("file.upload.progress")
                .description("File upload progress")
                .tags("upload_id", uploadId)
                .register(meterRegistry, () -> progress);
    }

    // ========================= 文件解析相关指标 =========================

    /**
     * 记录文件解析开始
     */
    public Timer.Sample startFileParsingTimer() {
        performanceMetricsCollector.incrementActiveFileParsingTasks();
        return Timer.start(meterRegistry);
    }

    /**
     * 记录文件解析成功
     */
    public void recordFileParsingSuccess(Timer.Sample sample, String fileType, long recordCount) {
        performanceMetricsCollector.decrementActiveFileParsingTasks();
        sample.stop(fileProcessingTimer.tag("result", "success").tag("file_type", fileType));
        fileParsingSuccessCounter.increment(Tags.of("file_type", fileType));
        
        // 记录解析的记录数
        Gauge.builder("file.parsing.records.count")
                .description("Number of records parsed from file")
                .tags("file_type", fileType)
                .register(meterRegistry, () -> recordCount);
    }

    /**
     * 记录文件解析失败
     */
    public void recordFileParsingFailure(Timer.Sample sample, String fileType, String errorType) {
        performanceMetricsCollector.decrementActiveFileParsingTasks();
        sample.stop(fileProcessingTimer.tag("result", "failure").tag("file_type", fileType));
        fileParsingFailureCounter.increment(
                Tags.of(
                        "file_type", fileType,
                        "error_type", errorType
                )
        );
    }

    // ========================= 数据处理相关指标 =========================

    /**
     * 记录数据处理开始
     */
    public Timer.Sample startDataProcessingTimer() {
        performanceMetricsCollector.incrementActiveDataProcessingTasks();
        return Timer.start(meterRegistry);
    }

    /**
     * 记录数据处理成功
     */
    public void recordDataProcessingSuccess(Timer.Sample sample, String dataType) {
        performanceMetricsCollector.decrementActiveDataProcessingTasks();
        sample.stop(dataProcessingTimer.tag("result", "success").tag("data_type", dataType));
        dataProcessingSuccessCounter.increment(Tags.of("data_type", dataType));
        performanceMetricsCollector.incrementProcessedRecords(1);
    }

    /**
     * 记录数据处理失败
     */
    public void recordDataProcessingFailure(Timer.Sample sample, String dataType, String errorType) {
        performanceMetricsCollector.decrementActiveDataProcessingTasks();
        sample.stop(dataProcessingTimer.tag("result", "failure").tag("data_type", dataType));
        dataProcessingFailureCounter.increment(
                Tags.of(
                        "data_type", dataType,
                        "error_type", errorType
                )
        );
    }

    /**
     * 记录批量数据处理
     */
    public void recordBatchDataProcessing(int batchSize, long duration, int successCount, int failureCount) {
        // 记录批量大小
        DistributionSummary.builder("data.batch.size")
                .description("Batch processing size")
                .register(meterRegistry)
                .record(batchSize);
        
        // 记录批量处理时间
        Timer.builder("data.batch.duration")
                .description("Batch processing duration")
                .register(meterRegistry)
                .record(duration, TimeUnit.MILLISECONDS);
        
        // 更新成功和失败计数
        performanceMetricsCollector.incrementProcessedRecords(successCount);
    }

    // ========================= 数据库相关指标 =========================

    /**
     * 记录数据库查询
     */
    public Timer.Sample startDatabaseQueryTimer() {
        return Timer.start(meterRegistry);
    }

    /**
     * 记录数据库查询完成
     */
    public void recordDatabaseQuery(Timer.Sample sample, String operation, String table, boolean success) {
        sample.stop(databaseQueryTimer
                .tag("operation", operation)
                .tag("table", table)
                .tag("success", String.valueOf(success)));
    }

    // ========================= Redis相关指标 =========================

    /**
     * 记录Redis操作
     */
    public Timer.Sample startRedisOperationTimer() {
        return Timer.start(meterRegistry);
    }

    /**
     * 记录Redis操作完成
     */
    public void recordRedisOperation(Timer.Sample sample, String operation, boolean success) {
        sample.stop(redisOperationTimer
                .tag("operation", operation)
                .tag("success", String.valueOf(success)));
    }

    /**
     * 记录缓存命中率
     */
    public void recordCacheHitRatio(String cacheType, double hitRatio) {
        Gauge.builder("cache.hit.ratio")
                .description("Cache hit ratio")
                .tags("cache_type", cacheType)
                .register(meterRegistry, () -> hitRatio);
    }

    // ========================= 系统资源相关指标 =========================

    /**
     * 记录自定义业务指标
     */
    public void recordCustomMetric(String metricName, double value, Tags tags) {
        Gauge.builder(metricName)
                .tags(tags)
                .register(meterRegistry, () -> value);
    }

    /**
     * 记录事件计数
     */
    public void recordEvent(String eventName, Tags tags) {
        Counter.builder(eventName)
                .tags(tags)
                .register(meterRegistry)
                .increment();
    }

    /**
     * 记录分布统计
     */
    public void recordDistribution(String metricName, double value, Tags tags) {
        DistributionSummary.builder(metricName)
                .tags(tags)
                .register(meterRegistry)
                .record(value);
    }

    // ========================= 私有工具方法 =========================

    /**
     * 根据文件大小分类
     */
    private String getSizeCategory(long fileSize) {
        if (fileSize < 1024 * 1024) { // < 1MB
            return "small";
        } else if (fileSize < 10 * 1024 * 1024) { // < 10MB
            return "medium";
        } else if (fileSize < 100 * 1024 * 1024) { // < 100MB
            return "large";
        } else {
            return "huge";
        }
    }
}