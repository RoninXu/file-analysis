package com.ronin.controller;

import com.ronin.mapper.DataProcessingResultMapper;
import com.ronin.model.ApiResponse;
import com.ronin.service.DependencyCacheManager;
import com.ronin.service.InstanceCoordinationService;
import com.ronin.service.LoadBalancerService;
import com.ronin.service.BatchStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/data")
@Tag(name = "数据查询管理", description = "数据查询和系统状态相关接口")
public class DataQueryController {

    private static final Logger log = LoggerFactory.getLogger(DataQueryController.class);

    @Autowired
    private DataProcessingResultMapper dataProcessingResultMapper;

    @Autowired
    private DependencyCacheManager dependencyCacheManager;

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    @Autowired
    private LoadBalancerService loadBalancerService;

    @Autowired
    private BatchStorageService batchStorageService;

    @GetMapping("/results/task/{taskId}")
    @Operation(summary = "查询任务处理结果", description = "根据任务ID查询所有处理结果")
    public ApiResponse<List<DataProcessingResultMapper.DataProcessingResultEntity>> getTaskResults(
            @Parameter(description = "任务ID") @PathVariable String taskId) {
        
        try {
            if (taskId == null || taskId.trim().isEmpty()) {
                return ApiResponse.error("任务ID不能为空");
            }
            
            List<DataProcessingResultMapper.DataProcessingResultEntity> results = 
                    dataProcessingResultMapper.findByTaskId(taskId);
            
            log.info("查询任务处理结果: taskId={}, count={}", taskId, results.size());
            return ApiResponse.success(results);
            
        } catch (Exception e) {
            log.error("查询任务处理结果失败: taskId={}", taskId, e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/results/business/{businessId}")
    @Operation(summary = "查询业务数据处理结果", description = "根据业务ID查询最新的处理结果")
    public ApiResponse<DataProcessingResultMapper.DataProcessingResultEntity> getBusinessResult(
            @Parameter(description = "业务ID") @PathVariable String businessId) {
        
        try {
            if (businessId == null || businessId.trim().isEmpty()) {
                return ApiResponse.error("业务ID不能为空");
            }
            
            DataProcessingResultMapper.DataProcessingResultEntity result = 
                    dataProcessingResultMapper.findLatestByBusinessId(businessId);
            
            if (result == null) {
                return ApiResponse.error("未找到处理结果");
            }
            
            log.info("查询业务数据处理结果: businessId={}", businessId);
            return ApiResponse.success(result);
            
        } catch (Exception e) {
            log.error("查询业务数据处理结果失败: businessId={}", businessId, e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/results/status/{status}")
    @Operation(summary = "按状态查询处理结果", description = "根据处理状态查询结果列表")
    public ApiResponse<List<DataProcessingResultMapper.DataProcessingResultEntity>> getResultsByStatus(
            @Parameter(description = "处理状态") @PathVariable String status,
            @Parameter(description = "查询数量限制") @RequestParam(defaultValue = "100") Integer limit) {
        
        try {
            if (status == null || status.trim().isEmpty()) {
                return ApiResponse.error("处理状态不能为空");
            }
            
            if (limit <= 0 || limit > 1000) {
                limit = 100; // 默认限制
            }
            
            List<DataProcessingResultMapper.DataProcessingResultEntity> results = 
                    dataProcessingResultMapper.findByStatus(status, limit);
            
            log.info("按状态查询处理结果: status={}, limit={}, count={}", status, limit, results.size());
            return ApiResponse.success(results);
            
        } catch (Exception e) {
            log.error("按状态查询处理结果失败: status={}", status, e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/stats/task/{taskId}")
    @Operation(summary = "查询任务统计信息", description = "获取任务的处理统计信息")
    public ApiResponse<Map<String, Object>> getTaskStats(
            @Parameter(description = "任务ID") @PathVariable String taskId) {
        
        try {
            if (taskId == null || taskId.trim().isEmpty()) {
                return ApiResponse.error("任务ID不能为空");
            }
            
            Map<String, Object> stats = new HashMap<>();
            
            // 总数统计
            int totalCount = dataProcessingResultMapper.countByTaskId(taskId);
            int successCount = dataProcessingResultMapper.countByTaskIdAndStatus(taskId, "SUCCESS");
            int failedCount = dataProcessingResultMapper.countByTaskIdAndStatus(taskId, "FAILED");
            
            stats.put("totalCount", totalCount);
            stats.put("successCount", successCount);
            stats.put("failedCount", failedCount);
            stats.put("successRate", totalCount > 0 ? (double) successCount / totalCount * 100 : 0.0);
            
            log.info("查询任务统计信息: taskId={}, total={}, success={}, failed={}", 
                    taskId, totalCount, successCount, failedCount);
            
            return ApiResponse.success(stats);
            
        } catch (Exception e) {
            log.error("查询任务统计信息失败: taskId={}", taskId, e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/stats/dependency")
    @Operation(summary = "查询依赖数据统计", description = "获取依赖数据的统计信息")
    public ApiResponse<DependencyCacheManager.DependencyStats> getDependencyStats() {
        
        try {
            DependencyCacheManager.DependencyStats stats = dependencyCacheManager.getDependencyStats();
            
            log.info("查询依赖数据统计: {}", stats);
            return ApiResponse.success(stats);
            
        } catch (Exception e) {
            log.error("查询依赖数据统计失败", e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/cluster/instances")
    @Operation(summary = "查询集群实例信息", description = "获取所有活跃实例的信息")
    public ApiResponse<List<InstanceCoordinationService.InstanceInfo>> getClusterInstances() {
        
        try {
            List<InstanceCoordinationService.InstanceInfo> instances = 
                    instanceCoordinationService.getActiveInstances();
            
            log.info("查询集群实例信息: count={}", instances.size());
            return ApiResponse.success(instances);
            
        } catch (Exception e) {
            log.error("查询集群实例信息失败", e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/cluster/load/{instanceId}")
    @Operation(summary = "查询实例负载信息", description = "获取指定实例的负载信息")
    public ApiResponse<LoadBalancerService.InstanceLoadInfo> getInstanceLoad(
            @Parameter(description = "实例ID") @PathVariable String instanceId) {
        
        try {
            if (instanceId == null || instanceId.trim().isEmpty()) {
                return ApiResponse.error("实例ID不能为空");
            }
            
            LoadBalancerService.InstanceLoadInfo loadInfo = 
                    loadBalancerService.getInstanceLoadInfo(instanceId);
            
            log.info("查询实例负载信息: instanceId={}, load={}", instanceId, loadInfo);
            return ApiResponse.success(loadInfo);
            
        } catch (Exception e) {
            log.error("查询实例负载信息失败: instanceId={}", instanceId, e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/batch/info")
    @Operation(summary = "查询批量存储信息", description = "获取批量存储服务的状态信息")
    public ApiResponse<BatchStorageService.BatchInfo> getBatchStorageInfo() {
        
        try {
            BatchStorageService.BatchInfo batchInfo = batchStorageService.getBatchInfo();
            
            log.info("查询批量存储信息: {}", batchInfo);
            return ApiResponse.success(batchInfo);
            
        } catch (Exception e) {
            log.error("查询批量存储信息失败", e);
            return ApiResponse.error("查询失败: " + e.getMessage());
        }
    }

    @PostMapping("/batch/flush")
    @Operation(summary = "强制刷新批量存储", description = "强制处理当前批量队列中的所有数据")
    public ApiResponse<String> flushBatchStorage() {
        
        try {
            batchStorageService.flushBatch();
            
            log.info("强制刷新批量存储完成");
            return ApiResponse.success("批量存储已刷新");
            
        } catch (Exception e) {
            log.error("强制刷新批量存储失败", e);
            return ApiResponse.error("刷新失败: " + e.getMessage());
        }
    }

    @PostMapping("/dependency/cleanup")
    @Operation(summary = "清理过期依赖数据", description = "手动触发依赖数据清理")
    public ApiResponse<String> cleanupDependencies() {
        
        try {
            dependencyCacheManager.cleanupExpiredDependencies();
            
            log.info("依赖数据清理完成");
            return ApiResponse.success("依赖数据已清理");
            
        } catch (Exception e) {
            log.error("依赖数据清理失败", e);
            return ApiResponse.error("清理失败: " + e.getMessage());
        }
    }
}