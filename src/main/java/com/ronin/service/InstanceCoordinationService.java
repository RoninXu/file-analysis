package com.ronin.service;

import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.net.InetAddress;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class InstanceCoordinationService {

    private static final Logger log = LoggerFactory.getLogger(InstanceCoordinationService.class);
    
    private static final String INSTANCE_REGISTRY_PREFIX = "instance:registry:";
    private static final String TASK_ASSIGNMENT_PREFIX = "task:assignment:";
    private static final String LOAD_BALANCER_PREFIX = "load:balancer:";
    
    @Value("${server.port:8080}")
    private String serverPort;
    
    @Value("${spring.application.name:file-analysis-system}")
    private String applicationName;
    
    @Autowired
    private RedisUtil redisUtil;
    
    private String instanceId;
    private String instanceInfo;
    private final Map<String, InstanceMetrics> localMetrics = new ConcurrentHashMap<>();
    private volatile boolean isLeader = false;

    @PostConstruct
    public void initialize() {
        try {
            // 生成实例ID
            String hostName = InetAddress.getLocalHost().getHostName();
            String hostAddress = InetAddress.getLocalHost().getHostAddress();
            this.instanceId = String.format("%s_%s_%s_%d", 
                    applicationName, hostName, hostAddress, System.currentTimeMillis());
            
            this.instanceInfo = String.format("%s:%s", hostAddress, serverPort);
            
            log.info("实例协调服务初始化: instanceId={}, instanceInfo={}", instanceId, instanceInfo);
            
            // 注册实例
            registerInstance();
            
            // 初始化本地指标
            initializeLocalMetrics();
            
        } catch (Exception e) {
            log.error("实例协调服务初始化失败", e);
        }
    }

    @PreDestroy
    public void shutdown() {
        try {
            log.info("实例协调服务关闭: instanceId={}", instanceId);
            unregisterInstance();
        } catch (Exception e) {
            log.error("实例协调服务关闭失败", e);
        }
    }

    /**
     * 注册实例到Redis
     */
    public void registerInstance() {
        try {
            String key = INSTANCE_REGISTRY_PREFIX + instanceId;
            Map<String, String> instanceData = new HashMap<>();
            instanceData.put("instanceId", instanceId);
            instanceData.put("instanceInfo", instanceInfo);
            instanceData.put("status", "ACTIVE");
            instanceData.put("registeredTime", String.valueOf(System.currentTimeMillis()));
            instanceData.put("lastHeartbeat", String.valueOf(System.currentTimeMillis()));
            instanceData.put("applicationName", applicationName);
            
            Map<String, Object> instanceDataObj = new HashMap<>(instanceData);
            redisUtil.hmset(key, instanceDataObj);
            redisUtil.expire(key, Duration.ofSeconds(90)); // 90秒过期，需要定期心跳续期
            
            log.info("实例注册成功: instanceId={}", instanceId);
            
        } catch (Exception e) {
            log.error("实例注册失败: instanceId={}", instanceId, e);
        }
    }

    /**
     * 注销实例
     */
    public void unregisterInstance() {
        try {
            String key = INSTANCE_REGISTRY_PREFIX + instanceId;
            redisUtil.del(key);
            
            // 清理任务分配
            cleanupInstanceTasks();
            
            log.info("实例注销成功: instanceId={}", instanceId);
            
        } catch (Exception e) {
            log.error("实例注销失败: instanceId={}", instanceId, e);
        }
    }

    /**
     * 定期心跳，每30秒执行一次
     */
    @Scheduled(fixedRate = 30000)
    public void sendHeartbeat() {
        try {
            String key = INSTANCE_REGISTRY_PREFIX + instanceId;
            
            // 更新心跳时间和状态
            redisUtil.hset(key, "lastHeartbeat", String.valueOf(System.currentTimeMillis()));
            redisUtil.hset(key, "status", "ACTIVE");
            
            // 更新实例指标
            updateInstanceMetrics(key);
            
            // 续期TTL
            redisUtil.expire(key, Duration.ofSeconds(90));
            
            log.debug("发送心跳: instanceId={}", instanceId);
            
        } catch (Exception e) {
            log.error("发送心跳失败: instanceId={}", instanceId, e);
        }
    }

    /**
     * 清理失效实例，每60秒执行一次
     */
    @Scheduled(fixedRate = 60000)
    public void cleanupStaleInstances() {
        try {
            Set<String> allInstanceKeys = redisUtil.keys(INSTANCE_REGISTRY_PREFIX + "*");
            List<String> allInstanceKeysList = new ArrayList<>(allInstanceKeys != null ? allInstanceKeys : new HashSet<>());
            long currentTime = System.currentTimeMillis();
            
            for (String key : allInstanceKeys) {
                Map<Object, Object> instanceData = redisUtil.hgetAll(key);
                if (instanceData != null && !instanceData.isEmpty()) {
                    String lastHeartbeatStr = (String) instanceData.get("lastHeartbeat");
                    if (lastHeartbeatStr != null) {
                        long lastHeartbeat = Long.parseLong(lastHeartbeatStr);
                        
                        // 如果超过120秒没有心跳，认为实例失效
                        if (currentTime - lastHeartbeat > 120000) {
                            String staleInstanceId = (String) instanceData.get("instanceId");
                            log.warn("发现失效实例: instanceId={}, lastHeartbeat={}", 
                                    staleInstanceId, new Date(lastHeartbeat));
                            
                            // 删除失效实例
                            redisUtil.del(key);
                            
                            // 重新分配失效实例的任务
                            redistributeInstanceTasks(staleInstanceId);
                        }
                    }
                }
            }
            
        } catch (Exception e) {
            log.error("清理失效实例失败", e);
        }
    }

    /**
     * 选举领导者，每分钟执行一次
     */
    @Scheduled(fixedRate = 60000)
    public void electLeader() {
        try {
            String leaderKey = "cluster:leader";
            String currentLeader = (String) redisUtil.get(leaderKey);
            
            // 检查当前领导者是否还活着
            boolean leaderAlive = false;
            if (currentLeader != null) {
                String leaderInstanceKey = INSTANCE_REGISTRY_PREFIX + currentLeader;
                leaderAlive = redisUtil.hasKey(leaderInstanceKey);
            }
            
            // 如果没有领导者或当前领导者失效，进行选举
            if (currentLeader == null || !leaderAlive) {
                List<InstanceInfo> activeInstances = getActiveInstances();
                if (!activeInstances.isEmpty()) {
                    // 选择注册时间最早的实例作为领导者
                    InstanceInfo leader = activeInstances.stream()
                            .min(Comparator.comparing(InstanceInfo::getRegisteredTime))
                            .orElse(null);
                    
                    if (leader != null) {
                        redisUtil.setex(leaderKey, leader.getInstanceId(), 120); // 2分钟过期
                        
                        boolean wasLeader = isLeader;
                        isLeader = leader.getInstanceId().equals(instanceId);
                        
                        if (isLeader && !wasLeader) {
                            log.info("成为集群领导者: instanceId={}", instanceId);
                            onBecomeLeader();
                        } else if (!isLeader && wasLeader) {
                            log.info("不再是集群领导者: instanceId={}", instanceId);
                            onLoseLeadership();
                        }
                    }
                }
            } else {
                isLeader = currentLeader.equals(instanceId);
            }
            
        } catch (Exception e) {
            log.error("领导者选举失败", e);
        }
    }

    /**
     * 获取活跃实例列表
     */
    public List<InstanceInfo> getActiveInstances() {
        try {
            Set<String> instanceKeys = redisUtil.keys(INSTANCE_REGISTRY_PREFIX + "*");
            List<InstanceInfo> instances = new ArrayList<>();
            
            if (instanceKeys != null) {
                for (String key : instanceKeys) {
                    Map<Object, Object> data = redisUtil.hgetAll(key);
                if (data != null && "ACTIVE".equals(data.get("status"))) {
                    InstanceInfo info = new InstanceInfo();
                    info.setInstanceId((String) data.get("instanceId"));
                    info.setInstanceInfo((String) data.get("instanceInfo"));
                    info.setStatus((String) data.get("status"));
                    info.setRegisteredTime(Long.parseLong((String) data.get("registeredTime")));
                    info.setLastHeartbeat(Long.parseLong((String) data.get("lastHeartbeat")));
                    info.setApplicationName((String) data.get("applicationName"));
                    
                    instances.add(info);
                }
                }
            }
            
            return instances;
            
        } catch (Exception e) {
            log.error("获取活跃实例列表失败", e);
            return new ArrayList<>();
        }
    }

    /**
     * 根据负载均衡策略选择实例
     */
    public String selectInstanceForTask(String taskType) {
        List<InstanceInfo> instances = getActiveInstances();
        if (instances.isEmpty()) {
            return instanceId; // 如果没有其他实例，返回当前实例
        }
        
        // 简单的轮询负载均衡
        String balancerKey = LOAD_BALANCER_PREFIX + taskType;
        Long counter = redisUtil.incr(balancerKey);
        redisUtil.expire(balancerKey, Duration.ofSeconds(3600)); // 1小时过期
        
        int index = (int) (counter % instances.size());
        return instances.get(index).getInstanceId();
    }

    /**
     * 检查任务是否应该由当前实例处理
     */
    public boolean shouldProcessTask(String taskId, String taskType) {
        String assignedInstance = selectInstanceForTask(taskType);
        return instanceId.equals(assignedInstance);
    }

    // 私有方法
    private void initializeLocalMetrics() {
        localMetrics.put("cpuUsage", new InstanceMetrics("cpuUsage", 0.0));
        localMetrics.put("memoryUsage", new InstanceMetrics("memoryUsage", 0.0));
        localMetrics.put("activeTasks", new InstanceMetrics("activeTasks", 0.0));
        localMetrics.put("queueSize", new InstanceMetrics("queueSize", 0.0));
    }

    private void updateInstanceMetrics(String instanceKey) {
        try {
            // 更新CPU使用率（简化实现）
            double cpuUsage = getCurrentCpuUsage();
            localMetrics.get("cpuUsage").setValue(cpuUsage);
            redisUtil.hset(instanceKey, "cpuUsage", String.valueOf(cpuUsage));
            
            // 更新内存使用率
            double memoryUsage = getCurrentMemoryUsage();
            localMetrics.get("memoryUsage").setValue(memoryUsage);
            redisUtil.hset(instanceKey, "memoryUsage", String.valueOf(memoryUsage));
            
            // 更新其他指标...
            
        } catch (Exception e) {
            log.error("更新实例指标失败", e);
        }
    }

    private double getCurrentCpuUsage() {
        // 简化的CPU使用率计算
        return Math.random() * 100; // 实际应该使用系统API获取
    }

    private double getCurrentMemoryUsage() {
        Runtime runtime = Runtime.getRuntime();
        long totalMemory = runtime.totalMemory();
        long freeMemory = runtime.freeMemory();
        return ((double) (totalMemory - freeMemory) / totalMemory) * 100;
    }

    private void cleanupInstanceTasks() {
        // 清理当前实例分配的任务
        log.info("清理实例任务: instanceId={}", instanceId);
    }

    private void redistributeInstanceTasks(String failedInstanceId) {
        // 重新分配失效实例的任务
        log.info("重新分配失效实例的任务: failedInstanceId={}", failedInstanceId);
    }

    private void onBecomeLeader() {
        log.info("开始执行领导者职责");
        // 执行只有领导者才能做的任务，如协调全局任务分配、监控集群状态等
    }

    private void onLoseLeadership() {
        log.info("停止执行领导者职责");
        // 停止执行领导者特有的任务
    }

    // Getter方法
    public String getInstanceId() {
        return instanceId;
    }

    public String getInstanceInfo() {
        return instanceInfo;
    }

    public boolean isLeader() {
        return isLeader;
    }

    /**
     * 实例信息类
     */
    public static class InstanceInfo {
        private String instanceId;
        private String instanceInfo;
        private String status;
        private long registeredTime;
        private long lastHeartbeat;
        private String applicationName;

        // Getters and Setters
        public String getInstanceId() { return instanceId; }
        public void setInstanceId(String instanceId) { this.instanceId = instanceId; }
        
        public String getInstanceInfo() { return instanceInfo; }
        public void setInstanceInfo(String instanceInfo) { this.instanceInfo = instanceInfo; }
        
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        
        public long getRegisteredTime() { return registeredTime; }
        public void setRegisteredTime(long registeredTime) { this.registeredTime = registeredTime; }
        
        public long getLastHeartbeat() { return lastHeartbeat; }
        public void setLastHeartbeat(long lastHeartbeat) { this.lastHeartbeat = lastHeartbeat; }
        
        public String getApplicationName() { return applicationName; }
        public void setApplicationName(String applicationName) { this.applicationName = applicationName; }
    }

    /**
     * 实例指标类
     */
    public static class InstanceMetrics {
        private String name;
        private double value;
        private long timestamp;

        public InstanceMetrics(String name, double value) {
            this.name = name;
            this.value = value;
            this.timestamp = System.currentTimeMillis();
        }

        // Getters and Setters
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        
        public double getValue() { return value; }
        public void setValue(double value) { 
            this.value = value; 
            this.timestamp = System.currentTimeMillis();
        }
        
        public long getTimestamp() { return timestamp; }
        public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    }
}