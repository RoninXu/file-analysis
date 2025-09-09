package com.ronin.service;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Service
public class DistributedLockService {

    private static final Logger log = LoggerFactory.getLogger(DistributedLockService.class);
    
    private static final String FILE_PARSING_LOCK_PREFIX = "parsing:lock:";
    private static final String TASK_PROCESSING_LOCK_PREFIX = "processing:lock:";
    private static final String DEPENDENCY_LOCK_PREFIX = "dependency:lock:";
    
    @Autowired
    private RedissonClient redissonClient;

    /**
     * 获取文件解析锁
     */
    public boolean acquireFileParsingLock(String fileId, Duration lockTimeout) {
        String lockKey = FILE_PARSING_LOCK_PREFIX + fileId;
        return acquireLock(lockKey, lockTimeout);
    }

    /**
     * 释放文件解析锁
     */
    public void releaseFileParsingLock(String fileId) {
        String lockKey = FILE_PARSING_LOCK_PREFIX + fileId;
        releaseLock(lockKey);
    }

    /**
     * 获取任务处理锁
     */
    public boolean acquireTaskProcessingLock(String taskId, Duration lockTimeout) {
        String lockKey = TASK_PROCESSING_LOCK_PREFIX + taskId;
        return acquireLock(lockKey, lockTimeout);
    }

    /**
     * 释放任务处理锁
     */
    public void releaseTaskProcessingLock(String taskId) {
        String lockKey = TASK_PROCESSING_LOCK_PREFIX + taskId;
        releaseLock(lockKey);
    }

    /**
     * 获取依赖数据锁
     */
    public boolean acquireDependencyLock(String dependencyId, Duration lockTimeout) {
        String lockKey = DEPENDENCY_LOCK_PREFIX + dependencyId;
        return acquireLock(lockKey, lockTimeout);
    }

    /**
     * 释放依赖数据锁
     */
    public void releaseDependencyLock(String dependencyId) {
        String lockKey = DEPENDENCY_LOCK_PREFIX + dependencyId;
        releaseLock(lockKey);
    }

    /**
     * 执行带锁的操作 - 自动管理锁的获取和释放
     */
    public <T> T executeWithLock(String lockKey, Duration lockTimeout, Supplier<T> operation) {
        RLock lock = redissonClient.getLock(lockKey);
        boolean acquired = false;
        
        try {
            acquired = lock.tryLock(0, lockTimeout.toSeconds(), TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("获取分布式锁失败: lockKey={}, timeout={}", lockKey, lockTimeout);
                throw new LockAcquisitionException("无法获取分布式锁: " + lockKey);
            }
            
            log.debug("成功获取分布式锁: lockKey={}", lockKey);
            return operation.get();
            
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LockAcquisitionException("获取分布式锁被中断: " + lockKey, e);
        } finally {
            if (acquired && lock.isHeldByCurrentThread()) {
                lock.unlock();
                log.debug("释放分布式锁: lockKey={}", lockKey);
            }
        }
    }

    /**
     * 执行带锁的操作 - 无返回值版本
     */
    public void executeWithLock(String lockKey, Duration lockTimeout, Runnable operation) {
        executeWithLock(lockKey, lockTimeout, () -> {
            operation.run();
            return null;
        });
    }

    /**
     * 执行带文件解析锁的操作
     */
    public <T> T executeWithFileParsingLock(String fileId, Duration lockTimeout, Supplier<T> operation) {
        String lockKey = FILE_PARSING_LOCK_PREFIX + fileId;
        return executeWithLock(lockKey, lockTimeout, operation);
    }

    /**
     * 执行带任务处理锁的操作
     */
    public <T> T executeWithTaskProcessingLock(String taskId, Duration lockTimeout, Supplier<T> operation) {
        String lockKey = TASK_PROCESSING_LOCK_PREFIX + taskId;
        return executeWithLock(lockKey, lockTimeout, operation);
    }

    /**
     * 执行带依赖数据锁的操作
     */
    public <T> T executeWithDependencyLock(String dependencyId, Duration lockTimeout, Supplier<T> operation) {
        String lockKey = DEPENDENCY_LOCK_PREFIX + dependencyId;
        return executeWithLock(lockKey, lockTimeout, operation);
    }

    /**
     * 检查锁是否被持有
     */
    public boolean isLocked(String lockKey) {
        RLock lock = redissonClient.getLock(lockKey);
        return lock.isLocked();
    }

    /**
     * 检查文件解析锁是否被持有
     */
    public boolean isFileParsingLocked(String fileId) {
        String lockKey = FILE_PARSING_LOCK_PREFIX + fileId;
        return isLocked(lockKey);
    }

    /**
     * 获取锁的剩余时间
     */
    public long getLockRemainingTime(String lockKey) {
        RLock lock = redissonClient.getLock(lockKey);
        return lock.remainTimeToLive();
    }

    /**
     * 尝试续期锁
     */
    public boolean renewLock(String lockKey, Duration additionalTime) {
        RLock lock = redissonClient.getLock(lockKey);
        if (lock.isHeldByCurrentThread()) {
            try {
                return lock.tryLock(0, additionalTime.toSeconds(), TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    // 私有方法
    private boolean acquireLock(String lockKey, Duration lockTimeout) {
        RLock lock = redissonClient.getLock(lockKey);
        
        try {
            boolean acquired = lock.tryLock(0, lockTimeout.toSeconds(), TimeUnit.SECONDS);
            if (acquired) {
                log.debug("成功获取分布式锁: lockKey={}, timeout={}", lockKey, lockTimeout);
            } else {
                log.warn("获取分布式锁失败: lockKey={}, timeout={}", lockKey, lockTimeout);
            }
            return acquired;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("获取分布式锁被中断: lockKey={}", lockKey, e);
            return false;
        }
    }

    private void releaseLock(String lockKey) {
        RLock lock = redissonClient.getLock(lockKey);
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
            log.debug("释放分布式锁: lockKey={}", lockKey);
        } else {
            log.warn("尝试释放未持有的锁: lockKey={}", lockKey);
        }
    }

    /**
     * 锁获取异常
     */
    public static class LockAcquisitionException extends RuntimeException {
        public LockAcquisitionException(String message) {
            super(message);
        }

        public LockAcquisitionException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * 锁信息类
     */
    public static class LockInfo {
        private final String lockKey;
        private final boolean locked;
        private final long remainingTime;
        private final String holderInfo;

        public LockInfo(String lockKey, boolean locked, long remainingTime, String holderInfo) {
            this.lockKey = lockKey;
            this.locked = locked;
            this.remainingTime = remainingTime;
            this.holderInfo = holderInfo;
        }

        public String getLockKey() { return lockKey; }
        public boolean isLocked() { return locked; }
        public long getRemainingTime() { return remainingTime; }
        public String getHolderInfo() { return holderInfo; }
    }

    /**
     * 获取锁的详细信息
     */
    public LockInfo getLockInfo(String lockKey) {
        RLock lock = redissonClient.getLock(lockKey);
        return new LockInfo(
                lockKey,
                lock.isLocked(),
                lock.remainTimeToLive(),
                lock.isHeldByCurrentThread() ? "当前线程" : "其他持有者"
        );
    }
}