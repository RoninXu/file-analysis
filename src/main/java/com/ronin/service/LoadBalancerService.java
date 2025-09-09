package com.ronin.service;

import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class LoadBalancerService {

    private static final Logger log = LoggerFactory.getLogger(LoadBalancerService.class);

    @Autowired
    private InstanceCoordinationService instanceCoordinationService;

    @Autowired
    private RedisUtil redisUtil;

    /**
     * 负载均衡策略枚举
     */
    public enum LoadBalanceStrategy {
        ROUND_ROBIN,    // 轮询
        LEAST_LOADED,   // 最少负载
        RANDOM,         // 随机
        CONSISTENT_HASH // 一致性哈希
    }

    /**
     * 根据策略选择实例处理任务
     */
    public String selectInstance(String taskId, String taskType, LoadBalanceStrategy strategy) {
        List<InstanceCoordinationService.InstanceInfo> activeInstances = 
                instanceCoordinationService.getActiveInstances();

        if (activeInstances.isEmpty()) {
            log.warn("没有可用的活跃实例");
            return instanceCoordinationService.getInstanceId(); // 返回当前实例
        }

        if (activeInstances.size() == 1) {
            return activeInstances.get(0).getInstanceId();
        }

        switch (strategy) {
            case ROUND_ROBIN:
                return selectByRoundRobin(taskType, activeInstances);
            case LEAST_LOADED:
                return selectByLeastLoaded(activeInstances);
            case RANDOM:
                return selectByRandom(activeInstances);
            case CONSISTENT_HASH:
                return selectByConsistentHash(taskId, activeInstances);
            default:
                return selectByRoundRobin(taskType, activeInstances);
        }
    }

    /**
     * 轮询策略
     */
    private String selectByRoundRobin(String taskType, List<InstanceCoordinationService.InstanceInfo> instances) {
        String counterKey = "load_balancer:round_robin:" + taskType;
        Long counter = redisUtil.incr(counterKey);
        redisUtil.expire(counterKey, Duration.ofSeconds(3600)); // 1小时过期

        int index = (int) (counter % instances.size());
        String selectedInstance = instances.get(index).getInstanceId();

        log.debug("轮询策略选择实例: taskType={}, selectedInstance={}, counter={}", 
                 taskType, selectedInstance, counter);

        return selectedInstance;
    }

    /**
     * 最少负载策略
     */
    private String selectByLeastLoaded(List<InstanceCoordinationService.InstanceInfo> instances) {
        InstanceCoordinationService.InstanceInfo leastLoadedInstance = null;
        double minLoad = Double.MAX_VALUE;

        for (InstanceCoordinationService.InstanceInfo instance : instances) {
            double load = calculateInstanceLoad(instance.getInstanceId());
            if (load < minLoad) {
                minLoad = load;
                leastLoadedInstance = instance;
            }
        }

        String selectedInstance = leastLoadedInstance != null ? 
                leastLoadedInstance.getInstanceId() : instances.get(0).getInstanceId();

        log.debug("最少负载策略选择实例: selectedInstance={}, load={}", selectedInstance, minLoad);

        return selectedInstance;
    }

    /**
     * 随机策略
     */
    private String selectByRandom(List<InstanceCoordinationService.InstanceInfo> instances) {
        int randomIndex = ThreadLocalRandom.current().nextInt(instances.size());
        String selectedInstance = instances.get(randomIndex).getInstanceId();

        log.debug("随机策略选择实例: selectedInstance={}, index={}", selectedInstance, randomIndex);

        return selectedInstance;
    }

    /**
     * 一致性哈希策略
     */
    private String selectByConsistentHash(String taskId, List<InstanceCoordinationService.InstanceInfo> instances) {
        int hash = Math.abs(taskId.hashCode());
        int index = hash % instances.size();
        String selectedInstance = instances.get(index).getInstanceId();

        log.debug("一致性哈希策略选择实例: taskId={}, selectedInstance={}, hash={}", 
                 taskId, selectedInstance, hash);

        return selectedInstance;
    }

    /**
     * 计算实例负载
     */
    private double calculateInstanceLoad(String instanceId) {
        try {
            String instanceKey = "instance:registry:" + instanceId;
            
            // 获取CPU使用率
            String cpuUsageStr = (String) redisUtil.hget(instanceKey, "cpuUsage");
            double cpuUsage = cpuUsageStr != null ? Double.parseDouble(cpuUsageStr) : 0.0;
            
            // 获取内存使用率
            String memoryUsageStr = (String) redisUtil.hget(instanceKey, "memoryUsage");
            double memoryUsage = memoryUsageStr != null ? Double.parseDouble(memoryUsageStr) : 0.0;
            
            // 获取活跃任务数
            String activeTasksStr = (String) redisUtil.hget(instanceKey, "activeTasks");
            double activeTasks = activeTasksStr != null ? Double.parseDouble(activeTasksStr) : 0.0;
            
            // 加权计算综合负载 (CPU 40% + 内存 30% + 任务数 30%)
            double totalLoad = (cpuUsage * 0.4) + (memoryUsage * 0.3) + (activeTasks * 0.3);
            
            log.debug("计算实例负载: instanceId={}, cpu={}, memory={}, tasks={}, total={}", 
                     instanceId, cpuUsage, memoryUsage, activeTasks, totalLoad);
            
            return totalLoad;
            
        } catch (Exception e) {
            log.error("计算实例负载失败: instanceId={}", instanceId, e);
            return 100.0; // 发生错误时返回高负载，避免选择该实例
        }
    }

    /**
     * 检查实例是否健康
     */
    public boolean isInstanceHealthy(String instanceId) {
        try {
            String instanceKey = "instance:registry:" + instanceId;
            
            if (!redisUtil.hasKey(instanceKey)) {
                return false;
            }
            
            // 检查最后心跳时间
            String lastHeartbeatStr = (String) redisUtil.hget(instanceKey, "lastHeartbeat");
            if (lastHeartbeatStr != null) {
                long lastHeartbeat = Long.parseLong(lastHeartbeatStr);
                long currentTime = System.currentTimeMillis();
                
                // 如果超过60秒没有心跳，认为不健康
                if (currentTime - lastHeartbeat > 60000) {
                    return false;
                }
            }
            
            // 检查负载是否过高
            double load = calculateInstanceLoad(instanceId);
            if (load > 90.0) { // 负载超过90%认为不健康
                log.warn("实例负载过高: instanceId={}, load={}", instanceId, load);
                return false;
            }
            
            return true;
            
        } catch (Exception e) {
            log.error("检查实例健康状态失败: instanceId={}", instanceId, e);
            return false;
        }
    }

    /**
     * 获取实例的详细负载信息
     */
    public InstanceLoadInfo getInstanceLoadInfo(String instanceId) {
        try {
            String instanceKey = "instance:registry:" + instanceId;
            
            String cpuUsageStr = (String) redisUtil.hget(instanceKey, "cpuUsage");
            String memoryUsageStr = (String) redisUtil.hget(instanceKey, "memoryUsage");
            String activeTasksStr = (String) redisUtil.hget(instanceKey, "activeTasks");
            String queueSizeStr = (String) redisUtil.hget(instanceKey, "queueSize");
            
            double cpuUsage = cpuUsageStr != null ? Double.parseDouble(cpuUsageStr) : 0.0;
            double memoryUsage = memoryUsageStr != null ? Double.parseDouble(memoryUsageStr) : 0.0;
            double activeTasks = activeTasksStr != null ? Double.parseDouble(activeTasksStr) : 0.0;
            double queueSize = queueSizeStr != null ? Double.parseDouble(queueSizeStr) : 0.0;
            
            double totalLoad = calculateInstanceLoad(instanceId);
            boolean healthy = isInstanceHealthy(instanceId);
            
            return new InstanceLoadInfo(instanceId, cpuUsage, memoryUsage, 
                                      activeTasks, queueSize, totalLoad, healthy);
            
        } catch (Exception e) {
            log.error("获取实例负载信息失败: instanceId={}", instanceId, e);
            return new InstanceLoadInfo(instanceId, 0, 0, 0, 0, 100, false);
        }
    }

    /**
     * 为特定任务类型选择最佳实例
     */
    public String selectBestInstance(String taskId, String taskType) {
        // 默认使用最少负载策略
        return selectInstance(taskId, taskType, LoadBalanceStrategy.LEAST_LOADED);
    }

    /**
     * 检查当前实例是否应该处理该任务
     */
    public boolean shouldCurrentInstanceProcess(String taskId, String taskType) {
        String selectedInstance = selectBestInstance(taskId, taskType);
        String currentInstanceId = instanceCoordinationService.getInstanceId();
        return currentInstanceId.equals(selectedInstance);
    }

    /**
     * 实例负载信息类
     */
    public static class InstanceLoadInfo {
        private final String instanceId;
        private final double cpuUsage;
        private final double memoryUsage;
        private final double activeTasks;
        private final double queueSize;
        private final double totalLoad;
        private final boolean healthy;

        public InstanceLoadInfo(String instanceId, double cpuUsage, double memoryUsage, 
                              double activeTasks, double queueSize, double totalLoad, boolean healthy) {
            this.instanceId = instanceId;
            this.cpuUsage = cpuUsage;
            this.memoryUsage = memoryUsage;
            this.activeTasks = activeTasks;
            this.queueSize = queueSize;
            this.totalLoad = totalLoad;
            this.healthy = healthy;
        }

        // Getters
        public String getInstanceId() { return instanceId; }
        public double getCpuUsage() { return cpuUsage; }
        public double getMemoryUsage() { return memoryUsage; }
        public double getActiveTasks() { return activeTasks; }
        public double getQueueSize() { return queueSize; }
        public double getTotalLoad() { return totalLoad; }
        public boolean isHealthy() { return healthy; }

        @Override
        public String toString() {
            return String.format("InstanceLoadInfo{instanceId='%s', cpu=%.2f, memory=%.2f, " +
                               "tasks=%.2f, queue=%.2f, load=%.2f, healthy=%s}", 
                               instanceId, cpuUsage, memoryUsage, activeTasks, queueSize, totalLoad, healthy);
        }
    }
}