package com.ronin.service;

import com.ronin.mapper.DataProcessingResultMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.Collectors;

@Service
public class BatchStorageService {

    private static final Logger log = LoggerFactory.getLogger(BatchStorageService.class);

    @Value("${business.file-processing.batch-size:1000}")
    private int batchSize;

    @Autowired
    private DataProcessingResultMapper dataProcessingResultMapper;

    private final BlockingQueue<DataProcessingService.ProcessingResult> batchQueue = new LinkedBlockingQueue<>();
    private ScheduledExecutorService scheduledExecutor;
    private volatile boolean running = true;
    private volatile String currentTaskId = "unknown";

    @PostConstruct
    public void startBatchProcessor() {
        log.info("启动批量存储服务，批量大小: {}", batchSize);
        
        scheduledExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "batch-storage-processor");
            thread.setDaemon(true);
            return thread;
        });
        
        // 每5秒处理一次批量数据
        scheduledExecutor.scheduleAtFixedRate(this::processBatch, 5, 5, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void shutdown() {
        log.info("关闭批量存储服务");
        running = false;
        
        if (scheduledExecutor != null) {
            scheduledExecutor.shutdown();
            try {
                if (!scheduledExecutor.awaitTermination(30, TimeUnit.SECONDS)) {
                    scheduledExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                scheduledExecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        
        // 处理剩余的数据
        if (!batchQueue.isEmpty()) {
            log.info("处理关闭时剩余的批量数据: {}", batchQueue.size());
            processBatch();
        }
    }

    /**
     * 设置当前任务ID
     */
    public void setCurrentTaskId(String taskId) {
        this.currentTaskId = taskId;
        log.debug("设置批量存储任务ID: {}", taskId);
    }

    /**
     * 添加处理结果到批量队列
     */
    public void addToBatch(DataProcessingService.ProcessingResult result) {
        if (!running) {
            log.warn("批量存储服务已关闭，忽略数据: businessId={}", 
                     result.getRecord().getBusinessId());
            return;
        }
        
        try {
            boolean added = batchQueue.offer(result, 1, TimeUnit.SECONDS);
            if (!added) {
                log.warn("批量队列已满，数据添加超时: businessId={}", 
                         result.getRecord().getBusinessId());
            } else {
                log.trace("数据已添加到批量队列: businessId={}, queueSize={}", 
                         result.getRecord().getBusinessId(), batchQueue.size());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("添加数据到批量队列被中断: businessId={}", 
                     result.getRecord().getBusinessId(), e);
        }
    }

    /**
     * 处理批量数据
     */
    private void processBatch() {
        if (!running) {
            return;
        }
        
        List<DataProcessingService.ProcessingResult> batch = new ArrayList<>();
        
        try {
            // 收集批量数据
            batchQueue.drainTo(batch, batchSize);
            
            if (batch.isEmpty()) {
                return;
            }
            
            log.debug("开始处理批量数据: size={}", batch.size());
            
            // 分类处理成功和失败的数据
            List<DataProcessingService.ProcessingResult> successResults = new ArrayList<>();
            List<DataProcessingService.ProcessingResult> failedResults = new ArrayList<>();
            
            for (DataProcessingService.ProcessingResult result : batch) {
                if (result.isSuccess()) {
                    successResults.add(result);
                } else {
                    failedResults.add(result);
                }
            }
            
            // 分别存储成功和失败的数据
            if (!successResults.isEmpty()) {
                storeSuccessResults(successResults);
            }
            
            if (!failedResults.isEmpty()) {
                storeFailedResults(failedResults);
            }
            
            log.info("批量存储完成: total={}, success={}, failed={}", 
                    batch.size(), successResults.size(), failedResults.size());
                    
        } catch (Exception e) {
            log.error("批量存储处理失败: batchSize={}", batch.size(), e);
            
            // 重新放回队列进行重试（简单的重试机制）
            for (DataProcessingService.ProcessingResult result : batch) {
                boolean requeued = batchQueue.offer(result);
                if (!requeued) {
                    log.error("重新入队失败，数据可能丢失: businessId={}", 
                             result.getRecord().getBusinessId());
                }
            }
        }
    }

    /**
     * 存储成功的处理结果
     */
    @Transactional
    private void storeSuccessResults(List<DataProcessingService.ProcessingResult> results) {
        try {
            log.debug("存储成功处理结果: count={}", results.size());
            
            // 转换为数据库实体
            List<DataProcessingResultMapper.DataProcessingResultEntity> entities = results.stream()
                    .map(result -> {
                        DataProcessingResultMapper.DataProcessingResultEntity entity = 
                                DataProcessingResultMapper.DataProcessingResultEntity.fromProcessingResult(result);
                        entity.setTaskId(currentTaskId);
                        return entity;
                    })
                    .collect(Collectors.toList());

            // 分批进行批量插入，避免单次插入过多数据
            int insertBatchSize = Math.min(batchSize, 500); // 限制单次批量插入数量
            for (int i = 0; i < entities.size(); i += insertBatchSize) {
                int endIndex = Math.min(i + insertBatchSize, entities.size());
                List<DataProcessingResultMapper.DataProcessingResultEntity> subList = entities.subList(i, endIndex);
                
                int insertedCount = dataProcessingResultMapper.batchInsert(subList);
                log.debug("批量插入成功结果: 请求={}, 实际插入={}", subList.size(), insertedCount);
            }
            
            log.info("成功处理结果存储完成: count={}", results.size());
            
        } catch (Exception e) {
            log.error("存储成功处理结果失败: count={}", results.size(), e);
            throw e;
        }
    }

    /**
     * 存储失败的处理结果
     */
    @Transactional
    private void storeFailedResults(List<DataProcessingService.ProcessingResult> results) {
        try {
            log.debug("存储失败处理结果: count={}", results.size());
            
            // 转换为数据库实体，失败的结果也要存储便于排查问题
            List<DataProcessingResultMapper.DataProcessingResultEntity> entities = results.stream()
                    .map(result -> {
                        DataProcessingResultMapper.DataProcessingResultEntity entity = 
                                DataProcessingResultMapper.DataProcessingResultEntity.fromProcessingResult(result);
                        entity.setTaskId(currentTaskId);
                        entity.setProcessingStatus("FAILED");
                        return entity;
                    })
                    .collect(Collectors.toList());

            // 分批进行批量插入
            int insertBatchSize = Math.min(batchSize, 500);
            for (int i = 0; i < entities.size(); i += insertBatchSize) {
                int endIndex = Math.min(i + insertBatchSize, entities.size());
                List<DataProcessingResultMapper.DataProcessingResultEntity> subList = entities.subList(i, endIndex);
                
                int insertedCount = dataProcessingResultMapper.batchInsert(subList);
                log.debug("批量插入失败结果: 请求={}, 实际插入={}", subList.size(), insertedCount);
            }
            
            log.info("失败处理结果存储完成: count={}", results.size());
            
        } catch (Exception e) {
            log.error("存储失败处理结果失败: count={}", results.size(), e);
            throw e;
        }
    }

    /**
     * 存储单个成功结果
     */
    private void storeSuccessResult(DataProcessingService.ProcessingResult result) {
        // TODO: 实现具体的数据库存储逻辑
        // 例如：将结果插入到 data_processing_results 表
        log.trace("存储成功结果: businessId={}, calculatedValue={}", 
                 result.getRecord().getBusinessId(), 
                 result.getRecord().getCalculatedValue());
    }

    /**
     * 存储单个失败结果
     */
    private void storeFailedResult(DataProcessingService.ProcessingResult result) {
        // TODO: 实现具体的错误数据存储逻辑
        log.trace("存储失败结果: businessId={}, error={}", 
                 result.getRecord().getBusinessId(), 
                 result.getErrorMessage());
    }

    /**
     * 获取批量队列当前大小
     */
    public int getBatchQueueSize() {
        return batchQueue.size();
    }

    /**
     * 获取批量处理配置信息
     */
    public BatchInfo getBatchInfo() {
        return new BatchInfo(batchSize, batchQueue.size(), running);
    }

    /**
     * 强制处理当前队列中的所有数据
     */
    public void flushBatch() {
        log.info("强制处理批量数据: currentQueueSize={}", batchQueue.size());
        processBatch();
    }

    /**
     * 批量信息类
     */
    public static class BatchInfo {
        private final int batchSize;
        private final int currentQueueSize;
        private final boolean running;

        public BatchInfo(int batchSize, int currentQueueSize, boolean running) {
            this.batchSize = batchSize;
            this.currentQueueSize = currentQueueSize;
            this.running = running;
        }

        public int getBatchSize() { return batchSize; }
        public int getCurrentQueueSize() { return currentQueueSize; }
        public boolean isRunning() { return running; }
    }
}