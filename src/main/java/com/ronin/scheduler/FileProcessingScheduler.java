package com.ronin.scheduler;

import com.ronin.mapper.FileUploadMapper;
import com.ronin.mapper.TaskProgressMapper;
import com.ronin.model.FileUploadRecord;
import com.ronin.model.TaskProgress;
import com.ronin.service.ExcelParsingService;
import com.ronin.service.InstanceCoordinationService;
import com.ronin.service.LoadBalancerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文件处理定时任务调度器
 * 作为兜底机制，定期检查和处理遗漏的文件
 */
@Component
@ConditionalOnProperty(name = "app.scheduling.file-processing.enabled", havingValue = "true", matchIfMissing = true)
public class FileProcessingScheduler {

    private static final Logger log = LoggerFactory.getLogger(FileProcessingScheduler.class);

    @Autowired
    private FileUploadMapper fileUploadMapper;

    @Autowired
    private TaskProgressMapper taskProgressMapper;

    @Autowired
    private ExcelParsingService excelParsingService;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    @Autowired
    private LoadBalancerService loadBalancerService;

    /**
     * 检查并处理完成但未开始解析的文件
     * 每5分钟执行一次
     */
    @Scheduled(fixedRate = 5 * 60 * 1000, initialDelay = 60 * 1000)
    public void processCompletedFiles() {
        // 只有领导者实例执行这个任务，避免重复处理
        if (!instanceCoordinationService.isLeader()) {
            log.debug("当前实例不是领导者，跳过文件处理检查");
            return;
        }

        try {
            log.info("开始检查需要处理的已完成文件");

            // 查找上传完成但没有开始解析的文件
            List<FileUploadRecord> completedFiles = findCompletedButNotParsedFiles();

            if (completedFiles.isEmpty()) {
                log.debug("没有找到需要处理的文件");
                return;
            }

            log.info("找到 {} 个需要处理的文件", completedFiles.size());

            int processedCount = 0;
            for (FileUploadRecord fileRecord : completedFiles) {
                try {
                    // 检查是否应该由当前集群处理（可以基于文件特征进行分片）
                    String uploadId = fileRecord.getUploadId();
                    String taskType = "file-parsing-scheduled";
                    
                    // 使用一致性哈希确保同一文件总是被同一实例处理
                    String selectedInstance = loadBalancerService.selectInstance(uploadId, taskType, 
                            LoadBalancerService.LoadBalanceStrategy.CONSISTENT_HASH);
                    String currentInstance = instanceCoordinationService.getInstanceId();
                    
                    if (!currentInstance.equals(selectedInstance)) {
                        log.debug("文件由其他实例处理: uploadId={}, selectedInstance={}", 
                                uploadId, selectedInstance);
                        continue;
                    }

                    // 执行文件解析
                    String taskId = excelParsingService.parseExcelFile(fileRecord);
                    processedCount++;
                    
                    log.info("定时任务启动文件解析成功: uploadId={}, taskId={}", uploadId, taskId);

                } catch (Exception e) {
                    log.error("定时任务处理文件失败: uploadId={}", fileRecord.getUploadId(), e);
                }
            }

            log.info("定时任务完成，共处理 {} 个文件", processedCount);

        } catch (Exception e) {
            log.error("定时处理文件任务失败", e);
        }
    }

    /**
     * 检查长时间运行的任务
     * 每30分钟执行一次
     */
    @Scheduled(fixedRate = 30 * 60 * 1000, initialDelay = 10 * 60 * 1000)
    public void checkLongRunningTasks() {
        if (!instanceCoordinationService.isLeader()) {
            return;
        }

        try {
            log.info("开始检查长时间运行的任务");

            // 查找运行时间超过2小时的任务
            LocalDateTime cutoffTime = LocalDateTime.now().minusHours(2);
            List<TaskProgress> longRunningTasks = taskProgressMapper.findLongRunningTasks(cutoffTime);

            for (TaskProgress task : longRunningTasks) {
                log.warn("发现长时间运行任务: taskId={}, startTime={}, type={}", 
                        task.getTaskId(), task.getStartedTime(), task.getTaskType());

                // 可以发送告警或记录监控指标
                recordLongRunningTaskAlert(task);
            }

            if (!longRunningTasks.isEmpty()) {
                log.warn("发现 {} 个长时间运行的任务", longRunningTasks.size());
            }

        } catch (Exception e) {
            log.error("检查长时间运行任务失败", e);
        }
    }

    /**
     * 清理过期的任务记录
     * 每天凌晨2点执行
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void cleanupExpiredTasks() {
        if (!instanceCoordinationService.isLeader()) {
            return;
        }

        try {
            log.info("开始清理过期任务记录");

            // 清理7天前完成的任务记录
            LocalDateTime cutoffTime = LocalDateTime.now().minusDays(7);
            int deletedCount = taskProgressMapper.deleteCompletedTasksBefore(cutoffTime);

            log.info("清理过期任务记录完成，删除 {} 条记录", deletedCount);

        } catch (Exception e) {
            log.error("清理过期任务记录失败", e);
        }
    }

    /**
     * 重试失败的任务
     * 每15分钟执行一次
     */
    @Scheduled(fixedRate = 15 * 60 * 1000, initialDelay = 5 * 60 * 1000)
    public void retryFailedTasks() {
        if (!instanceCoordinationService.isLeader()) {
            return;
        }

        try {
            log.debug("开始检查失败需要重试的任务");

            // 查找失败的任务，且失败时间在1小时内，重试次数少于3次的任务
            LocalDateTime minFailTime = LocalDateTime.now().minusHours(1);
            List<TaskProgress> failedTasks = taskProgressMapper.findRetryableFailedTasks(minFailTime, 3);

            if (failedTasks.isEmpty()) {
                log.debug("没有找到需要重试的任务");
                return;
            }

            log.info("找到 {} 个需要重试的任务", failedTasks.size());

            int retriedCount = 0;
            for (TaskProgress failedTask : failedTasks) {
                try {
                    // 获取对应的文件记录
                    FileUploadRecord fileRecord = fileUploadMapper.findByTaskId(failedTask.getTaskId());
                    if (fileRecord == null) {
                        log.warn("未找到任务对应的文件记录: taskId={}", failedTask.getTaskId());
                        continue;
                    }

                    // 增加重试次数
                    taskProgressMapper.incrementRetryCount(failedTask.getTaskId());

                    // 重新执行解析
                    String newTaskId = excelParsingService.parseExcelFile(fileRecord);
                    retriedCount++;

                    log.info("重试任务执行成功: originalTaskId={}, newTaskId={}, uploadId={}", 
                            failedTask.getTaskId(), newTaskId, fileRecord.getUploadId());

                } catch (Exception e) {
                    log.error("重试任务失败: taskId={}", failedTask.getTaskId(), e);
                }
            }

            log.info("任务重试完成，共重试 {} 个任务", retriedCount);

        } catch (Exception e) {
            log.error("重试失败任务异常", e);
        }
    }

    /**
     * 查找上传完成但没有开始解析的文件
     */
    private List<FileUploadRecord> findCompletedButNotParsedFiles() {
        // 这里需要在FileUploadMapper中实现对应的查询方法
        // 查询条件：status = 'COMPLETED' 且 不存在对应的解析任务记录
        // 限制查询时间范围，比如最近24小时内完成的文件
        LocalDateTime since = LocalDateTime.now().minusHours(24);
        return fileUploadMapper.findCompletedFilesWithoutParsingTask(since);
    }

    /**
     * 记录长时间运行任务告警
     */
    private void recordLongRunningTaskAlert(TaskProgress task) {
        // 这里可以发送告警消息、记录监控指标等
        log.warn("长时间运行任务告警: taskId={}, duration={}ms", 
                task.getTaskId(), 
                System.currentTimeMillis() - task.getStartedTime().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
    }
}