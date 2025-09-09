package com.ronin.service;

import com.ronin.model.DataRecord;
import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class DependencyCacheManager {

    private static final Logger log = LoggerFactory.getLogger(DependencyCacheManager.class);
    
    private static final String DEPENDENCY_PREFIX = "dependency:";
    private static final String DEPENDENCY_META_PREFIX = "dependency:meta:";
    private static final String DEPENDENCY_INDEX_PREFIX = "dependency:index:";
    private static final String CIRCULAR_CHECK_PREFIX = "circular:check:";

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private DistributedLockService distributedLockService;

    // 本地缓存，用于减少Redis访问
    private final Map<String, CachedDependency> localCache = new ConcurrentHashMap<>();
    private final DelayQueue<CacheExpiration> expirationQueue = new DelayQueue<>();

    /**
     * 缓存依赖数据
     */
    public void cacheDependencyData(DataRecord record, String taskId) {
        if (record == null || record.getBusinessId() == null) {
            return;
        }

        String dependencyId = record.getBusinessId();
        
        distributedLockService.executeWithDependencyLock(dependencyId, Duration.ofSeconds(30), () -> {
            try {
                log.debug("缓存依赖数据: dependencyId={}, taskId={}", dependencyId, taskId);

                // 缓存主要数据
                String dataKey = DEPENDENCY_PREFIX + dependencyId;
                redisUtil.setex(dataKey, record, 24 * 60 * 60); // 24小时过期

                // 缓存元数据
                cacheDependencyMetadata(dependencyId, record, taskId);

                // 更新索引
                updateDependencyIndex(dependencyId, record);

                // 本地缓存
                CachedDependency cachedDep = new CachedDependency(record, System.currentTimeMillis());
                localCache.put(dependencyId, cachedDep);
                expirationQueue.offer(new CacheExpiration(dependencyId, System.currentTimeMillis() + 300000)); // 5分钟本地缓存

                log.debug("依赖数据缓存成功: dependencyId={}", dependencyId);
                return null; // 添加返回值

            } catch (Exception e) {
                log.error("缓存依赖数据失败: dependencyId={}, taskId={}", dependencyId, taskId, e);
                throw new RuntimeException("缓存依赖数据失败", e);
            }
        });
    }

    /**
     * 获取依赖数据
     */
    public DataRecord getDependencyData(String dependencyId) {
        if (dependencyId == null || dependencyId.trim().isEmpty()) {
            return null;
        }

        try {
            // 先检查本地缓存
            CachedDependency cached = localCache.get(dependencyId);
            if (cached != null && !cached.isExpired()) {
                log.trace("从本地缓存获取依赖数据: dependencyId={}", dependencyId);
                return cached.getData();
            }

            // 从Redis获取
            String dataKey = DEPENDENCY_PREFIX + dependencyId;
            DataRecord record = (DataRecord) redisUtil.get(dataKey);
            
            if (record != null) {
                // 更新本地缓存
                localCache.put(dependencyId, new CachedDependency(record, System.currentTimeMillis()));
                log.trace("从Redis获取依赖数据: dependencyId={}", dependencyId);
            } else {
                log.debug("依赖数据不存在: dependencyId={}", dependencyId);
            }

            return record;

        } catch (Exception e) {
            log.error("获取依赖数据失败: dependencyId={}", dependencyId, e);
            return null;
        }
    }

    /**
     * 批量获取依赖数据
     */
    public Map<String, DataRecord> batchGetDependencyData(List<String> dependencyIds) {
        Map<String, DataRecord> result = new HashMap<>();
        
        if (dependencyIds == null || dependencyIds.isEmpty()) {
            return result;
        }

        List<String> missedIds = new ArrayList<>();

        // 先从本地缓存获取
        for (String dependencyId : dependencyIds) {
            CachedDependency cached = localCache.get(dependencyId);
            if (cached != null && !cached.isExpired()) {
                result.put(dependencyId, cached.getData());
            } else {
                missedIds.add(dependencyId);
            }
        }

        // 批量从Redis获取遗漏的数据
        if (!missedIds.isEmpty()) {
            List<String> redisKeys = missedIds.stream()
                    .map(id -> DEPENDENCY_PREFIX + id)
                    .collect(Collectors.toList());

            List<Object> redisValues = redisUtil.mget(redisKeys);
            
            for (int i = 0; i < missedIds.size(); i++) {
                Object value = redisValues.get(i);
                if (value instanceof DataRecord) {
                    String dependencyId = missedIds.get(i);
                    DataRecord record = (DataRecord) value;
                    result.put(dependencyId, record);
                    
                    // 更新本地缓存
                    localCache.put(dependencyId, new CachedDependency(record, System.currentTimeMillis()));
                }
            }
        }

        log.debug("批量获取依赖数据: 请求={}, 命中={}, 本地缓存命中={}", 
                 dependencyIds.size(), result.size(), dependencyIds.size() - missedIds.size());

        return result;
    }

    /**
     * 检查循环依赖
     */
    public boolean hasCircularDependency(String startId, List<String> dependencyIds) {
        if (dependencyIds == null || dependencyIds.isEmpty()) {
            return false;
        }

        Set<String> visited = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        
        return checkCircularDependencyRecursive(startId, visited, visiting);
    }

    /**
     * 获取依赖数据的统计信息
     */
    public DependencyStats getDependencyStats() {
        try {
            Set<String> allDependencyKeysSet = redisUtil.keys(DEPENDENCY_PREFIX + "*");
            Set<String> allMetaKeysSet = redisUtil.keys(DEPENDENCY_META_PREFIX + "*");
            List<String> allDependencyKeys = new ArrayList<>(allDependencyKeysSet != null ? allDependencyKeysSet : new HashSet<>());
            List<String> allMetaKeys = new ArrayList<>(allMetaKeysSet != null ? allMetaKeysSet : new HashSet<>());
            
            int totalDependencies = allDependencyKeys.size();
            int totalMetadata = allMetaKeys.size();
            int localCacheSize = localCache.size();
            
            // 统计依赖类型分布
            Map<String, Integer> typeDistribution = new HashMap<>();
            for (String key : allDependencyKeys) {
                try {
                    DataRecord record = (DataRecord) redisUtil.get(key);
                    if (record != null && record.getType() != null) {
                        typeDistribution.merge(record.getType(), 1, Integer::sum);
                    }
                } catch (Exception e) {
                    log.warn("统计依赖类型时出错: key={}", key, e);
                }
            }

            return new DependencyStats(totalDependencies, totalMetadata, localCacheSize, typeDistribution);

        } catch (Exception e) {
            log.error("获取依赖统计信息失败", e);
            return new DependencyStats(0, 0, 0, new HashMap<>());
        }
    }

    /**
     * 清理过期的依赖数据
     */
    public void cleanupExpiredDependencies() {
        try {
            log.info("开始清理过期的依赖数据");

            // 清理本地缓存中的过期项
            CacheExpiration expiredItem;
            while ((expiredItem = expirationQueue.poll()) != null) {
                localCache.remove(expiredItem.dependencyId);
            }

            // 清理Redis中的过期依赖索引
            cleanupExpiredDependencyIndex();

            log.info("依赖数据清理完成, 本地缓存大小: {}", localCache.size());

        } catch (Exception e) {
            log.error("清理过期依赖数据失败", e);
        }
    }

    /**
     * 预热依赖缓存
     */
    public void warmupDependencyCache(List<String> dependencyIds) {
        if (dependencyIds == null || dependencyIds.isEmpty()) {
            return;
        }

        log.info("开始预热依赖缓存: count={}", dependencyIds.size());

        try {
            Map<String, DataRecord> dependencies = batchGetDependencyData(dependencyIds);
            log.info("依赖缓存预热完成: 请求={}, 加载={}", dependencyIds.size(), dependencies.size());

        } catch (Exception e) {
            log.error("预热依赖缓存失败", e);
        }
    }

    // 私有方法
    private void cacheDependencyMetadata(String dependencyId, DataRecord record, String taskId) {
        String metaKey = DEPENDENCY_META_PREFIX + dependencyId;
        Map<String, String> metadata = new HashMap<>();
        metadata.put("type", record.getType());
        metadata.put("taskId", taskId);
        metadata.put("cacheTime", String.valueOf(System.currentTimeMillis()));
        metadata.put("rowNumber", String.valueOf(record.getRowNumber()));
        
        if (record.getDependencyIds() != null) {
            metadata.put("dependsOn", String.join(",", record.getDependencyIds()));
        }

        Map<String, Object> metadataObj = new HashMap<>(metadata);
        redisUtil.hmset(metaKey, metadataObj);
        redisUtil.expire(metaKey, Duration.ofSeconds(24 * 60 * 60));
    }

    private void updateDependencyIndex(String dependencyId, DataRecord record) {
        if (record.getType() != null) {
            String indexKey = DEPENDENCY_INDEX_PREFIX + record.getType();
            redisUtil.sadd(indexKey, dependencyId);
            redisUtil.expire(indexKey, Duration.ofSeconds(24 * 60 * 60));
        }
    }

    private boolean checkCircularDependencyRecursive(String currentId, Set<String> visited, Set<String> visiting) {
        if (visiting.contains(currentId)) {
            log.warn("检测到循环依赖: currentId={}", currentId);
            return true; // 发现循环依赖
        }

        if (visited.contains(currentId)) {
            return false; // 已经访问过，没有循环依赖
        }

        visiting.add(currentId);

        try {
            DataRecord record = getDependencyData(currentId);
            if (record != null && record.getDependencyIds() != null) {
                for (String depId : record.getDependencyIds()) {
                    if (checkCircularDependencyRecursive(depId, visited, visiting)) {
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            log.error("检查循环依赖时出错: currentId={}", currentId, e);
        }

        visiting.remove(currentId);
        visited.add(currentId);
        return false;
    }

    private void cleanupExpiredDependencyIndex() {
        try {
            Set<String> indexKeysSet = redisUtil.keys(DEPENDENCY_INDEX_PREFIX + "*");
            List<String> indexKeys = new ArrayList<>(indexKeysSet != null ? indexKeysSet : new HashSet<>());
            for (String indexKey : indexKeys) {
                // 检查索引中的每个依赖是否还存在
                Set<Object> members = redisUtil.smembers(indexKey);
                if (members != null) {
                    for (Object member : members) {
                        String memberStr = member.toString();
                        String dataKey = DEPENDENCY_PREFIX + memberStr;
                        if (!redisUtil.hasKey(dataKey)) {
                            redisUtil.srem(indexKey, member);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.error("清理过期依赖索引失败", e);
        }
    }

    /**
     * 缓存的依赖数据
     */
    private static class CachedDependency {
        private final DataRecord data;
        private final long cacheTime;
        private static final long TTL = 5 * 60 * 1000; // 5分钟

        public CachedDependency(DataRecord data, long cacheTime) {
            this.data = data;
            this.cacheTime = cacheTime;
        }

        public DataRecord getData() {
            return data;
        }

        public boolean isExpired() {
            return System.currentTimeMillis() - cacheTime > TTL;
        }
    }

    /**
     * 缓存过期项
     */
    private static class CacheExpiration implements Delayed {
        private final String dependencyId;
        private final long expirationTime;

        public CacheExpiration(String dependencyId, long expirationTime) {
            this.dependencyId = dependencyId;
            this.expirationTime = expirationTime;
        }

        @Override
        public long getDelay(TimeUnit unit) {
            return unit.convert(expirationTime - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
        }

        @Override
        public int compareTo(Delayed other) {
            return Long.compare(this.expirationTime, ((CacheExpiration) other).expirationTime);
        }
    }

    /**
     * 依赖统计信息
     */
    public static class DependencyStats {
        private final int totalDependencies;
        private final int totalMetadata;
        private final int localCacheSize;
        private final Map<String, Integer> typeDistribution;

        public DependencyStats(int totalDependencies, int totalMetadata, 
                             int localCacheSize, Map<String, Integer> typeDistribution) {
            this.totalDependencies = totalDependencies;
            this.totalMetadata = totalMetadata;
            this.localCacheSize = localCacheSize;
            this.typeDistribution = typeDistribution;
        }

        // Getters
        public int getTotalDependencies() { return totalDependencies; }
        public int getTotalMetadata() { return totalMetadata; }
        public int getLocalCacheSize() { return localCacheSize; }
        public Map<String, Integer> getTypeDistribution() { return typeDistribution; }

        @Override
        public String toString() {
            return String.format("DependencyStats{total=%d, metadata=%d, localCache=%d, types=%s}", 
                               totalDependencies, totalMetadata, localCacheSize, typeDistribution);
        }
    }
}