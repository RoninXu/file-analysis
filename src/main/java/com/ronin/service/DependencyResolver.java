package com.ronin.service;

import com.ronin.model.DataRecord;
import com.ronin.util.RedisUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DependencyResolver {

    private static final Logger log = LoggerFactory.getLogger(DependencyResolver.class);
    private static final String DEPENDENCY_PREFIX = "dependency:";

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private DependencyCacheManager dependencyCacheManager;

    public Map<String, Object> resolveDependencies(DataRecord record) throws DataProcessingService.DependencyNotReadyException {
        if (record.getDependencyIds() == null || record.getDependencyIds().isEmpty()) {
            return new HashMap<>();
        }

        // 检查循环依赖
        if (dependencyCacheManager.hasCircularDependency(record.getBusinessId(), record.getDependencyIds())) {
            log.error("检测到循环依赖: businessId={}, dependencies={}", 
                     record.getBusinessId(), record.getDependencyIds());
            throw new DataProcessingService.DependencyNotReadyException(
                    "检测到循环依赖: " + record.getBusinessId(), record.getDependencyIds());
        }

        // 批量获取依赖数据
        Map<String, DataRecord> dependencyRecords = dependencyCacheManager.batchGetDependencyData(record.getDependencyIds());
        
        // 检查遗漏的依赖
        List<String> missingDependencies = new ArrayList<>();
        for (String dependencyId : record.getDependencyIds()) {
            if (!dependencyRecords.containsKey(dependencyId)) {
                missingDependencies.add(dependencyId);
            }
        }

        if (!missingDependencies.isEmpty()) {
            log.debug("依赖数据未就绪: businessId={}, missingDependencies={}", 
                     record.getBusinessId(), missingDependencies);
            String message = String.format("依赖数据未就绪: businessId=%s, missingDependencies=%s",
                    record.getBusinessId(), missingDependencies);
            throw new DataProcessingService.DependencyNotReadyException(message, missingDependencies);
        }

        // 转换为Object类型的Map
        Map<String, Object> dependencies = new HashMap<>();
        dependencyRecords.forEach((key, value) -> dependencies.put(key, value));

        log.debug("所有依赖数据已解析: businessId={}, dependencyCount={}", 
                 record.getBusinessId(), dependencies.size());

        return dependencies;
    }

    private Object getDependencyData(String dependencyId) {
        try {
            String key = DEPENDENCY_PREFIX + dependencyId;
            return redisUtil.get(key);
        } catch (Exception e) {
            log.error("获取依赖数据失败: dependencyId={}", dependencyId, e);
            return null;
        }
    }

    public boolean isDependencyDataAvailable(String dependencyId) {
        try {
            String key = DEPENDENCY_PREFIX + dependencyId;
            return redisUtil.hasKey(key);
        } catch (Exception e) {
            log.error("检查依赖数据可用性失败: dependencyId={}", dependencyId, e);
            return false;
        }
    }

    public void cacheDependencyData(String dependencyId, Object data, long expireSeconds) {
        try {
            String key = DEPENDENCY_PREFIX + dependencyId;
            redisUtil.setex(key, data, (int) expireSeconds);
            log.debug("缓存依赖数据: dependencyId={}", dependencyId);
        } catch (Exception e) {
            log.error("缓存依赖数据失败: dependencyId={}", dependencyId, e);
        }
    }

    public void removeDependencyData(String dependencyId) {
        try {
            String key = DEPENDENCY_PREFIX + dependencyId;
            redisUtil.del(key);
            log.debug("删除依赖数据: dependencyId={}", dependencyId);
        } catch (Exception e) {
            log.error("删除依赖数据失败: dependencyId={}", dependencyId, e);
        }
    }

    public List<String> getAllDependencyIds() {
        try {
            return redisUtil.keys(DEPENDENCY_PREFIX + "*")
                    .stream()
                    .map(key -> key.substring(DEPENDENCY_PREFIX.length()))
                    .collect(java.util.stream.Collectors.toList());
        } catch (Exception e) {
            log.error("获取所有依赖数据ID失败", e);
            return new ArrayList<>();
        }
    }
}