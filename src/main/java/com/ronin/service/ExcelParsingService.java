package com.ronin.service;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.read.listener.ReadListener;
import com.ronin.model.DataRecord;
import com.ronin.model.FileUploadRecord;
import com.ronin.model.TaskProgress;
import com.ronin.mapper.TaskProgressMapper;
import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class ExcelParsingService {

    private static final Logger log = LoggerFactory.getLogger(ExcelParsingService.class);
    private static final String TASK_PROGRESS_PREFIX = "task:progress:";
    private static final String DEPENDENCY_PREFIX = "dependency:";

    @Value("${business.file-processing.batch-size:1000}")
    private int batchSize;

    @Autowired
    private TaskProgressMapper taskProgressMapper;

    @Autowired
    private S3FileService s3FileService;

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private KafkaTemplate<String, DataRecord> kafkaTemplate;

    @Autowired
    private DistributedLockService distributedLockService;

    @Autowired
    private DependencyCacheManager dependencyCacheManager;

    public CompletableFuture<String> parseExcelFileAsync(FileUploadRecord fileRecord) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return parseExcelFile(fileRecord);
            } catch (Exception e) {
                log.error("异步解析Excel文件失败: uploadId={}", fileRecord.getUploadId(), e);
                throw new RuntimeException("解析失败", e);
            }
        });
    }

    public String parseExcelFile(FileUploadRecord fileRecord) {
        String fileId = fileRecord.getUploadId();
        
        // 使用分布式锁确保同一文件只能被一个实例解析
        return distributedLockService.executeWithFileParsingLock(fileId, Duration.ofMinutes(30), () -> {
            String taskId = UUID.randomUUID().toString();
            
            try {
                log.info("获取文件解析锁成功，开始解析Excel文件: uploadId={}, taskId={}, fileName={}", 
                        fileRecord.getUploadId(), taskId, fileRecord.getFileName());

                // 检查文件是否已经在解析中
                if (isFileAlreadyBeingParsed(fileId)) {
                    log.warn("文件已在其他任务中解析: uploadId={}", fileId);
                    throw new IllegalStateException("文件正在解析中，请稍后重试");
                }

                // 创建任务进度记录
                TaskProgress taskProgress = new TaskProgress();
                taskProgress.setTaskId(taskId);
                taskProgress.setFileUploadId(fileRecord.getId());
                taskProgress.setTaskType(TaskProgress.TaskType.PARSING);
                taskProgress.setStatus(TaskProgress.TaskStatus.RUNNING);
                taskProgress.setTotalRecords(0);
                taskProgress.setProcessedRecords(0);
                taskProgress.setSuccessRecords(0);
                taskProgress.setFailedRecords(0);
                taskProgress.setStartedTime(LocalDateTime.now());

                taskProgressMapper.insert(taskProgress);

                // 初始化Redis进度缓存
                initializeTaskProgressCache(taskId, taskProgress);

                // 标记文件正在解析
                markFileAsParsing(fileId, taskId);

                // 流式解析Excel文件
                parseExcelWithListener(fileRecord.getS3Key(), taskId);

                // 更新任务状态为完成
                taskProgressMapper.updateStatus(taskId, TaskProgress.TaskStatus.COMPLETED);
                updateTaskProgressCache(taskId, "status", "COMPLETED");
                updateTaskProgressCache(taskId, "completed_time", System.currentTimeMillis());

                // 清除解析标记
                clearFileParsingMark(fileId);

                log.info("Excel文件解析完成: taskId={}, uploadId={}", taskId, fileRecord.getUploadId());
                return taskId;

            } catch (Exception e) {
                log.error("解析Excel文件失败: uploadId={}, taskId={}", fileRecord.getUploadId(), taskId, e);
                
                // 清除解析标记
                clearFileParsingMark(fileId);
                
                // 更新任务状态为失败
                taskProgressMapper.updateStatus(taskId, TaskProgress.TaskStatus.FAILED);
                updateTaskProgressCache(taskId, "status", "FAILED");
                updateTaskProgressCache(taskId, "error_message", e.getMessage());

                throw new RuntimeException("解析Excel文件失败", e);
            }
        });
    }

    private void parseExcelWithListener(String s3Key, String taskId) throws Exception {
        try (InputStream inputStream = s3FileService.downloadFile(s3Key)) {
            
            ExcelDataListener listener = new ExcelDataListener(taskId);
            
            EasyExcel.read(inputStream, DataRecord.class, listener)
                    .sheet()
                    .doRead();

            log.info("Excel解析监听器处理完成: taskId={}, totalProcessed={}", 
                    taskId, listener.getTotalProcessed());
                    
        } catch (Exception e) {
            log.error("Excel解析过程中出现异常: taskId={}", taskId, e);
            throw e;
        }
    }

    private void initializeTaskProgressCache(String taskId, TaskProgress taskProgress) {
        String key = TASK_PROGRESS_PREFIX + taskId;
        Map<String, String> progressMap = new HashMap<>();
        progressMap.put("task_id", taskId);
        progressMap.put("status", taskProgress.getStatus().name());
        progressMap.put("task_type", taskProgress.getTaskType().name());
        progressMap.put("total_records", "0");
        progressMap.put("processed_records", "0");
        progressMap.put("success_records", "0");
        progressMap.put("failed_records", "0");
        progressMap.put("start_time", String.valueOf(System.currentTimeMillis()));
        progressMap.put("last_update", String.valueOf(System.currentTimeMillis()));

        Map<String, Object> progressMapObj = new HashMap<>(progressMap);
        redisUtil.hmset(key, progressMapObj);
        redisUtil.expire(key, Duration.ofSeconds(7 * 24 * 60 * 60)); // 7天过期
    }

    private void updateTaskProgressCache(String taskId, String field, Object value) {
        String key = TASK_PROGRESS_PREFIX + taskId;
        redisUtil.hset(key, field, value.toString());
        redisUtil.hset(key, "last_update", String.valueOf(System.currentTimeMillis()));
    }

    public TaskProgress getTaskProgress(String taskId) {
        // 先从Redis获取实时进度
        String key = TASK_PROGRESS_PREFIX + taskId;
        Map<Object, Object> progressMap = redisUtil.hgetAll(key);
        
        if (progressMap != null && !progressMap.isEmpty()) {
            TaskProgress progress = new TaskProgress();
            progress.setTaskId(taskId);
            progress.setStatus(TaskProgress.TaskStatus.valueOf((String) progressMap.get("status")));
            progress.setTaskType(TaskProgress.TaskType.valueOf((String) progressMap.get("task_type")));
            progress.setTotalRecords(Integer.parseInt((String) progressMap.get("total_records")));
            progress.setProcessedRecords(Integer.parseInt((String) progressMap.get("processed_records")));
            progress.setSuccessRecords(Integer.parseInt((String) progressMap.get("success_records")));
            progress.setFailedRecords(Integer.parseInt((String) progressMap.get("failed_records")));
            
            if (progressMap.containsKey("error_message")) {
                progress.setErrorMessage((String) progressMap.get("error_message"));
            }
            
            return progress;
        }
        
        // Redis中没有数据，从数据库获取
        return taskProgressMapper.findByTaskId(taskId);
    }

    private class ExcelDataListener implements ReadListener<DataRecord> {
        private final String taskId;
        private final List<DataRecord> batchData = new ArrayList<>();
        private final AtomicInteger totalProcessed = new AtomicInteger(0);
        private final AtomicInteger successCount = new AtomicInteger(0);
        private final AtomicInteger failedCount = new AtomicInteger(0);

        public ExcelDataListener(String taskId) {
            this.taskId = taskId;
        }

        @Override
        public void invoke(DataRecord data, AnalysisContext context) {
            try {
                // 设置行号
                data.setRowNumber(context.readRowHolder().getRowIndex() + 1);
                
                // 预处理数据
                preprocessData(data, taskId);
                
                // 添加到批处理队列
                batchData.add(data);
                
                // 批量处理
                if (batchData.size() >= batchSize) {
                    processBatch();
                }
                
            } catch (Exception e) {
                log.error("处理Excel行数据失败: taskId={}, rowIndex={}", taskId, context.readRowHolder().getRowIndex(), e);
                failedCount.incrementAndGet();
            }
        }

        @Override
        public void doAfterAllAnalysed(AnalysisContext context) {
            // 处理剩余的数据
            if (!batchData.isEmpty()) {
                processBatch();
            }
            
            // 更新总记录数
            int totalRecords = totalProcessed.get();
            taskProgressMapper.updateTotalRecords(taskId, totalRecords);
            updateTaskProgressCache(taskId, "total_records", totalRecords);
            
            log.info("Excel数据解析完成: taskId={}, totalRecords={}, successCount={}, failedCount={}", 
                    taskId, totalRecords, successCount.get(), failedCount.get());
        }

        private void processBatch() {
            try {
                // 发送数据到Kafka进行处理
                for (DataRecord record : batchData) {
                    kafkaTemplate.send("data-processing", record.getBusinessId(), record);
                    successCount.incrementAndGet();
                }
                
                int processed = totalProcessed.addAndGet(batchData.size());
                
                // 更新进度
                TaskProgress progress = new TaskProgress();
                progress.setTaskId(taskId);
                progress.setProcessedRecords(processed);
                progress.setSuccessRecords(successCount.get());
                progress.setFailedRecords(failedCount.get());
                
                taskProgressMapper.updateProgress(progress);
                
                // 更新Redis缓存
                updateTaskProgressCache(taskId, "processed_records", processed);
                updateTaskProgressCache(taskId, "success_records", successCount.get());
                updateTaskProgressCache(taskId, "failed_records", failedCount.get());
                
                log.debug("批量处理完成: taskId={}, batchSize={}, totalProcessed={}", 
                         taskId, batchData.size(), processed);
                
                // 清空批处理队列
                batchData.clear();
                
            } catch (Exception e) {
                log.error("批量处理数据失败: taskId={}, batchSize={}", taskId, batchData.size(), e);
                failedCount.addAndGet(batchData.size());
            }
        }

        public int getTotalProcessed() {
            return totalProcessed.get();
        }
    }

    private void preprocessData(DataRecord data, String taskId) {
        try {
            // 解析依赖ID字符串
            if (data.getDependencyIdsStr() != null && !data.getDependencyIdsStr().trim().isEmpty()) {
                String[] depIds = data.getDependencyIdsStr().split(",");
                List<String> dependencyIds = new ArrayList<>();
                for (String depId : depIds) {
                    String trimmedId = depId.trim();
                    if (!trimmedId.isEmpty()) {
                        dependencyIds.add(trimmedId);
                    }
                }
                data.setDependencyIds(dependencyIds);
            }
            
            // 识别并缓存依赖数据
            if (isDependencyData(data)) {
                cacheDependencyData(data);
                log.debug("缓存依赖数据: taskId={}, businessId={}", taskId, data.getBusinessId());
            }
            
        } catch (Exception e) {
            log.error("预处理数据失败: taskId={}, businessId={}", taskId, data.getBusinessId(), e);
            data.setProcessingStatus(DataRecord.ProcessingStatus.FAILED);
            data.setErrorMessage("预处理失败: " + e.getMessage());
        }
    }

    private boolean isDependencyData(DataRecord data) {
        // 根据业务规则判断是否为依赖数据
        // 这里可以根据数据类型、内容等进行判断
        return data.getType() != null && 
               (data.getType().equals("REFERENCE_DATA") || data.getType().equals("LOOKUP_DATA"));
    }

    private void cacheDependencyData(DataRecord data) {
        // 使用新的依赖缓存管理器
        dependencyCacheManager.cacheDependencyData(data, "parsing-task");
    }

    private boolean isFileAlreadyBeingParsed(String fileId) {
        String key = "file:parsing:" + fileId;
        return redisUtil.hasKey(key);
    }

    private void markFileAsParsing(String fileId, String taskId) {
        String key = "file:parsing:" + fileId;
        Map<String, String> parsingInfo = new HashMap<>();
        parsingInfo.put("taskId", taskId);
        parsingInfo.put("startTime", String.valueOf(System.currentTimeMillis()));
        parsingInfo.put("instanceId", getInstanceId());
        
        Map<String, Object> parsingInfoObj = new HashMap<>(parsingInfo);
        redisUtil.hmset(key, parsingInfoObj);
        redisUtil.expire(key, Duration.ofSeconds(2 * 60 * 60)); // 2小时过期
    }

    private void clearFileParsingMark(String fileId) {
        String key = "file:parsing:" + fileId;
        redisUtil.del(key);
    }

    private String getInstanceId() {
        // 获取当前实例ID，可以使用IP+端口或其他唯一标识
        try {
            return java.net.InetAddress.getLocalHost().getHostName() + ":" + 
                   System.getProperty("server.port", "8080");
        } catch (Exception e) {
            return "instance-" + System.currentTimeMillis();
        }
    }
}