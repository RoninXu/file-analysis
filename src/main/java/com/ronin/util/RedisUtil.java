package com.ronin.util;

import org.redisson.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Component
public class RedisUtil {

    private static final Logger log = LoggerFactory.getLogger(RedisUtil.class);

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private RedissonClient redissonClient;

    // =============================String操作=============================

    public void set(String key, Object value) {
        try {
            redisTemplate.opsForValue().set(key, value);
        } catch (Exception e) {
            log.error("设置缓存失败, key: {}", key, e);
        }
    }

    public void set(String key, Object value, long timeout) {
        set(key, value, Duration.ofSeconds(timeout));
    }

    public void set(String key, Object value, Duration timeout) {
        try {
            redisTemplate.opsForValue().set(key, value, timeout);
        } catch (Exception e) {
            log.error("设置缓存失败, key: {}, timeout: {}", key, timeout, e);
        }
    }

    public Object get(String key) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            log.error("获取缓存失败, key: {}", key, e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String key, Class<T> clazz) {
        try {
            Object value = get(key);
            return value != null ? (T) value : null;
        } catch (Exception e) {
            log.error("获取缓存失败, key: {}, class: {}", key, clazz.getName(), e);
            return null;
        }
    }

    public boolean delete(String key) {
        try {
            return Boolean.TRUE.equals(redisTemplate.delete(key));
        } catch (Exception e) {
            log.error("删除缓存失败, key: {}", key, e);
            return false;
        }
    }

    public long delete(Collection<String> keys) {
        try {
            Long count = redisTemplate.delete(keys);
            return count != null ? count : 0;
        } catch (Exception e) {
            log.error("批量删除缓存失败, keys: {}", keys, e);
            return 0;
        }
    }

    public boolean exists(String key) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception e) {
            log.error("检查key存在性失败, key: {}", key, e);
            return false;
        }
    }

    public boolean expire(String key, Duration timeout) {
        try {
            return Boolean.TRUE.equals(redisTemplate.expire(key, timeout));
        } catch (Exception e) {
            log.error("设置过期时间失败, key: {}, timeout: {}", key, timeout, e);
            return false;
        }
    }

    public long getExpire(String key) {
        try {
            Long expire = redisTemplate.getExpire(key);
            return expire != null ? expire : -1;
        } catch (Exception e) {
            log.error("获取过期时间失败, key: {}", key, e);
            return -1;
        }
    }

    // =============================Hash操作=============================

    public void hset(String key, String hashKey, Object value) {
        try {
            redisTemplate.opsForHash().put(key, hashKey, value);
        } catch (Exception e) {
            log.error("设置Hash缓存失败, key: {}, hashKey: {}", key, hashKey, e);
        }
    }

    public Object hget(String key, String hashKey) {
        try {
            return redisTemplate.opsForHash().get(key, hashKey);
        } catch (Exception e) {
            log.error("获取Hash缓存失败, key: {}, hashKey: {}", key, hashKey, e);
            return null;
        }
    }

    public Map<Object, Object> hgetAll(String key) {
        try {
            return redisTemplate.opsForHash().entries(key);
        } catch (Exception e) {
            log.error("获取Hash所有值失败, key: {}", key, e);
            return null;
        }
    }

    public void hmset(String key, Map<String, Object> map) {
        try {
            redisTemplate.opsForHash().putAll(key, map);
        } catch (Exception e) {
            log.error("批量设置Hash缓存失败, key: {}", key, e);
        }
    }

    public boolean hdel(String key, String hashKey) {
        try {
            return redisTemplate.opsForHash().delete(key, hashKey) > 0;
        } catch (Exception e) {
            log.error("删除Hash字段失败, key: {}, hashKey: {}", key, hashKey, e);
            return false;
        }
    }

    // =============================List操作=============================

    public void lpush(String key, Object value) {
        try {
            redisTemplate.opsForList().leftPush(key, value);
        } catch (Exception e) {
            log.error("List左侧推入失败, key: {}", key, e);
        }
    }

    public void rpush(String key, Object value) {
        try {
            redisTemplate.opsForList().rightPush(key, value);
        } catch (Exception e) {
            log.error("List右侧推入失败, key: {}", key, e);
        }
    }

    public Object lpop(String key) {
        try {
            return redisTemplate.opsForList().leftPop(key);
        } catch (Exception e) {
            log.error("List左侧弹出失败, key: {}", key, e);
            return null;
        }
    }

    public Object rpop(String key) {
        try {
            return redisTemplate.opsForList().rightPop(key);
        } catch (Exception e) {
            log.error("List右侧弹出失败, key: {}", key, e);
            return null;
        }
    }

    public List<Object> lrange(String key, long start, long end) {
        try {
            return redisTemplate.opsForList().range(key, start, end);
        } catch (Exception e) {
            log.error("获取List范围值失败, key: {}, start: {}, end: {}", key, start, end, e);
            return null;
        }
    }

    // =============================Set操作=============================

    public void sadd(String key, Object... values) {
        try {
            redisTemplate.opsForSet().add(key, values);
        } catch (Exception e) {
            log.error("Set添加元素失败, key: {}", key, e);
        }
    }

    public Set<Object> smembers(String key) {
        try {
            return redisTemplate.opsForSet().members(key);
        } catch (Exception e) {
            log.error("获取Set所有成员失败, key: {}", key, e);
            return null;
        }
    }

    public boolean sismember(String key, Object value) {
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForSet().isMember(key, value));
        } catch (Exception e) {
            log.error("检查Set成员失败, key: {}, value: {}", key, value, e);
            return false;
        }
    }

    // =============================ZSet操作=============================

    public void zadd(String key, Object value, double score) {
        try {
            redisTemplate.opsForZSet().add(key, value, score);
        } catch (Exception e) {
            log.error("ZSet添加元素失败, key: {}, value: {}, score: {}", key, value, score, e);
        }
    }

    public Set<Object> zrange(String key, long start, long end) {
        try {
            return redisTemplate.opsForZSet().range(key, start, end);
        } catch (Exception e) {
            log.error("获取ZSet范围值失败, key: {}, start: {}, end: {}", key, start, end, e);
            return null;
        }
    }

    // =============================分布式锁操作=============================

    public RLock getLock(String lockKey) {
        return redissonClient.getLock(lockKey);
    }

    public boolean tryLock(String lockKey, long waitTime, long leaseTime, TimeUnit unit) {
        RLock lock = getLock(lockKey);
        try {
            return lock.tryLock(waitTime, leaseTime, unit);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("获取分布式锁被中断, lockKey: {}", lockKey, e);
            return false;
        }
    }

    public void unlock(String lockKey) {
        RLock lock = getLock(lockKey);
        if (lock.isHeldByCurrentThread()) {
            try {
                lock.unlock();
            } catch (Exception e) {
                log.error("释放分布式锁失败, lockKey: {}", lockKey, e);
            }
        }
    }

    // =============================任务进度专用操作=============================

    public void updateTaskProgress(String taskId, Map<String, Object> progressData) {
        String key = "task:progress:" + taskId;
        hmset(key, progressData);
        expire(key, Duration.ofDays(7));
    }

    public Map<Object, Object> getTaskProgress(String taskId) {
        String key = "task:progress:" + taskId;
        return hgetAll(key);
    }

    // =============================依赖数据缓存专用操作=============================

    public void cacheDependencyData(String businessId, Object data) {
        String key = "dependency:" + businessId;
        set(key, data, Duration.ofDays(1));
    }

    public Object getDependencyData(String businessId) {
        String key = "dependency:" + businessId;
        return get(key);
    }

    public boolean existsDependencyData(String businessId) {
        String key = "dependency:" + businessId;
        return exists(key);
    }

    // =============================文件上传分片状态=============================

    public void setChunkStatus(String uploadId, int chunkIndex, String status) {
        String key = "upload:chunks:" + uploadId;
        hset(key, "chunk_" + chunkIndex, status);
    }

    public String getChunkStatus(String uploadId, int chunkIndex) {
        String key = "upload:chunks:" + uploadId;
        return (String) hget(key, "chunk_" + chunkIndex);
    }

    public void setUploadMetadata(String uploadId, Map<String, Object> metadata) {
        String key = "upload:chunks:" + uploadId;
        hmset(key, metadata);
        expire(key, Duration.ofDays(1));
    }

    public Map<Object, Object> getUploadMetadata(String uploadId) {
        String key = "upload:chunks:" + uploadId;
        return hgetAll(key);
    }

    // =============================延迟重试队列=============================

    public void addToRetryQueue(String retryKey, Object retryData, long delaySeconds) {
        String key = "retry:queue:delayed";
        double score = System.currentTimeMillis() + (delaySeconds * 1000);
        zadd(key, retryKey + ":" + retryData.toString(), score);
    }

    public Set<Object> getReadyRetryTasks() {
        String key = "retry:queue:delayed";
        double maxScore = System.currentTimeMillis();
        return redisTemplate.opsForZSet().rangeByScore(key, 0, maxScore);
    }

    public void removeFromRetryQueue(String retryKey) {
        String key = "retry:queue:delayed";
        redisTemplate.opsForZSet().remove(key, retryKey);
    }

    // =============================缺失的方法实现=============================

    public void setex(String key, Object value, int seconds) {
        set(key, value, Duration.ofSeconds(seconds));
    }

    public List<Object> mget(List<String> keys) {
        try {
            return redisTemplate.opsForValue().multiGet(keys);
        } catch (Exception e) {
            log.error("批量获取缓存失败, keys: {}", keys, e);
            return null;
        }
    }

    public Set<String> keys(String pattern) {
        try {
            return redisTemplate.keys(pattern);
        } catch (Exception e) {
            log.error("获取匹配keys失败, pattern: {}", pattern, e);
            return null;
        }
    }

    public boolean del(String key) {
        return delete(key);
    }

    public boolean hasKey(String key) {
        return exists(key);
    }

    public Long incr(String key) {
        try {
            return redisTemplate.opsForValue().increment(key);
        } catch (Exception e) {
            log.error("递增操作失败, key: {}", key, e);
            return null;
        }
    }

    public List<Object> hmget(String key, String... hashKeys) {
        try {
            return redisTemplate.opsForHash().multiGet(key, List.of(hashKeys));
        } catch (Exception e) {
            log.error("批量获取Hash值失败, key: {}, hashKeys: {}", key, List.of(hashKeys), e);
            return null;
        }
    }

    public List<Object> hmget(String key) {
        try {
            Map<Object, Object> allEntries = hgetAll(key);
            return allEntries != null ? allEntries.values().stream().toList() : null;
        } catch (Exception e) {
            log.error("获取Hash所有值失败, key: {}", key, e);
            return null;
        }
    }

    public boolean srem(String key, Object value) {
        try {
            return redisTemplate.opsForSet().remove(key, value) > 0;
        } catch (Exception e) {
            log.error("删除Set元素失败, key: {}, value: {}", key, value, e);
            return false;
        }
    }
}