package com.ronin.monitoring;

import io.micrometer.core.instrument.*;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 性能指标收集器
 * 收集应用关键性能指标
 */
@Component
public class PerformanceMetricsCollector implements MeterBinder {

    private final MBeanServer mBeanServer = ManagementFactory.getPlatformMBeanServer();
    
    // 业务指标计数器
    private final AtomicLong activeFileParsingTasks = new AtomicLong(0);
    private final AtomicLong activeDataProcessingTasks = new AtomicLong(0);
    private final AtomicLong totalProcessedRecords = new AtomicLong(0);
    
    @Override
    public void bindTo(MeterRegistry registry) {
        // 1. JVM性能指标
        bindJvmMetrics(registry);
        
        // 2. 应用业务指标
        bindBusinessMetrics(registry);
        
        // 3. 数据库连接池指标
        bindDatabaseMetrics(registry);
        
        // 4. Kafka消费指标
        bindKafkaMetrics(registry);
        
        // 5. Redis连接指标
        bindRedisMetrics(registry);
    }

    /**
     * 绑定JVM相关指标
     */
    private void bindJvmMetrics(MeterRegistry registry) {
        // GC性能指标
        Gauge.builder("jvm.gc.total.time")
            .description("Total GC time in milliseconds")
            .register(registry, this, collector -> getTotalGcTime());

        // 堆外内存使用
        Gauge.builder("jvm.memory.direct.used")
            .description("Direct memory used in bytes")
            .register(registry, this, collector -> getDirectMemoryUsed());

        // 线程池活跃线程数
        Gauge.builder("thread.pool.active")
            .description("Active threads in thread pool")
            .register(registry, this, collector -> getActiveThreadCount());
    }

    /**
     * 绑定业务指标
     */
    private void bindBusinessMetrics(MeterRegistry registry) {
        // 活跃的文件解析任务数
        Gauge.builder("file.parsing.tasks.active")
            .description("Number of active file parsing tasks")
            .register(registry, activeFileParsingTasks, AtomicLong::get);

        // 活跃的数据处理任务数
        Gauge.builder("data.processing.tasks.active")
            .description("Number of active data processing tasks")
            .register(registry, activeDataProcessingTasks, AtomicLong::get);

        // 总处理记录数
        Counter.builder("data.records.processed.total")
            .description("Total number of processed data records")
            .register(registry);

        // 文件处理速度指标
        Timer.builder("file.processing.duration")
            .description("File processing duration")
            .register(registry);

        // 内存使用率
        Gauge.builder("system.memory.usage.ratio")
            .description("System memory usage ratio")
            .register(registry, this, collector -> getMemoryUsageRatio());
    }

    /**
     * 绑定数据库连接池指标
     */
    private void bindDatabaseMetrics(MeterRegistry registry) {
        // 数据库连接池活跃连接数
        Gauge.builder("database.connections.active")
            .description("Active database connections")
            .register(registry, this, collector -> getDatabaseActiveConnections());

        // 数据库连接池等待连接数
        Gauge.builder("database.connections.pending")
            .description("Pending database connections")
            .register(registry, this, collector -> getDatabasePendingConnections());

        // 数据库查询执行时间
        Timer.builder("database.query.execution.time")
            .description("Database query execution time")
            .register(registry);
    }

    /**
     * 绑定Kafka消费指标
     */
    private void bindKafkaMetrics(MeterRegistry registry) {
        // Kafka消费延迟
        Gauge.builder("kafka.consumer.lag")
            .description("Kafka consumer lag")
            .register(registry, this, collector -> getKafkaConsumerLag());

        // Kafka消息处理速率
        Gauge.builder("kafka.messages.processing.rate")
            .description("Kafka messages processing rate per second")
            .register(registry, this, collector -> getKafkaProcessingRate());
    }

    /**
     * 绑定Redis连接指标
     */
    private void bindRedisMetrics(MeterRegistry registry) {
        // Redis连接数
        Gauge.builder("redis.connections.active")
            .description("Active Redis connections")
            .register(registry, this, collector -> getRedisActiveConnections());

        // Redis命令执行时间
        Timer.builder("redis.command.execution.time")
            .description("Redis command execution time")
            .register(registry);

        // Redis缓存命中率
        Gauge.builder("redis.cache.hit.ratio")
            .description("Redis cache hit ratio")
            .register(registry, this, collector -> getRedisCacheHitRatio());
    }

    // ========================= 业务方法 =========================

    /**
     * 增加活跃文件解析任务数
     */
    public void incrementActiveFileParsingTasks() {
        activeFileParsingTasks.incrementAndGet();
    }

    /**
     * 减少活跃文件解析任务数
     */
    public void decrementActiveFileParsingTasks() {
        activeFileParsingTasks.decrementAndGet();
    }

    /**
     * 增加活跃数据处理任务数
     */
    public void incrementActiveDataProcessingTasks() {
        activeDataProcessingTasks.incrementAndGet();
    }

    /**
     * 减少活跃数据处理任务数
     */
    public void decrementActiveDataProcessingTasks() {
        activeDataProcessingTasks.decrementAndGet();
    }

    /**
     * 增加处理记录数
     */
    public void incrementProcessedRecords(long count) {
        totalProcessedRecords.addAndGet(count);
    }

    // ========================= 私有方法 =========================

    private double getTotalGcTime() {
        try {
            Long gcTime = (Long) mBeanServer.getAttribute(
                new ObjectName("java.lang:type=GarbageCollector,name=*"), "CollectionTime");
            return gcTime != null ? gcTime.doubleValue() : 0.0;
        } catch (Exception e) {
            return 0.0;
        }
    }

    private long getDirectMemoryUsed() {
        try {
            return (Long) mBeanServer.getAttribute(
                new ObjectName("java.nio:type=BufferPool,name=direct"), "MemoryUsed");
        } catch (Exception e) {
            return 0L;
        }
    }

    private int getActiveThreadCount() {
        return Thread.activeCount();
    }

    private double getMemoryUsageRatio() {
        Runtime runtime = Runtime.getRuntime();
        long totalMemory = runtime.totalMemory();
        long freeMemory = runtime.freeMemory();
        return (double) (totalMemory - freeMemory) / totalMemory;
    }

    private int getDatabaseActiveConnections() {
        // 这里需要根据实际的连接池实现来获取
        // 示例使用HikariCP的JMX指标
        try {
            return (Integer) mBeanServer.getAttribute(
                new ObjectName("com.zaxxer.hikari:type=Pool (*)"), "ActiveConnections");
        } catch (Exception e) {
            return 0;
        }
    }

    private int getDatabasePendingConnections() {
        try {
            return (Integer) mBeanServer.getAttribute(
                new ObjectName("com.zaxxer.hikari:type=Pool (*)"), "ThreadsAwaitingConnection");
        } catch (Exception e) {
            return 0;
        }
    }

    private long getKafkaConsumerLag() {
        // 这里需要从Kafka Consumer的JMX指标获取
        // 或者通过Kafka Admin API获取
        return 0L; // 简化实现
    }

    private double getKafkaProcessingRate() {
        // 计算每秒处理的消息数
        return 0.0; // 简化实现
    }

    private int getRedisActiveConnections() {
        // 从Redis客户端获取连接池信息
        return 0; // 简化实现
    }

    private double getRedisCacheHitRatio() {
        // 计算Redis缓存命中率
        return 0.0; // 简化实现
    }
}