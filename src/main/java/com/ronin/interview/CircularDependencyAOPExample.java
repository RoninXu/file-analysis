package com.ronin.interview;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

/**
 * 面试题：Spring循环依赖与AOP的综合应用
 * 
 * 问题背景：
 * 在Spring框架中，循环依赖和AOP都是常见的面试考点。本例展示了在存在循环依赖的情况下，
 * 如何正确使用AOP进行方法拦截，以及可能遇到的问题和解决方案。
 * 
 * 考察点：
 * 1. Spring如何解决循环依赖（三级缓存机制）
 * 2. AOP代理机制（JDK动态代理 vs CGLIB代理）
 * 3. @Lazy注解的作用和使用场景
 * 4. AOP与循环依赖结合时的执行顺序和代理创建时机
 * 5. 实际开发中如何避免和处理此类问题
 */
public class CircularDependencyAOPExample {

    /**
     * 业务服务A - 订单服务
     * 依赖于InventoryService来检查库存
     */
    @Service
    public static class OrderService {
        private static final Logger log = LoggerFactory.getLogger(OrderService.class);
        
        private final InventoryService inventoryService;
        
        // 面试问题1: 为什么这里可以不使用@Lazy？
        // 答案：Spring的三级缓存机制可以解决构造器注入的循环依赖问题
        @Autowired
        public OrderService(@Lazy InventoryService inventoryService) {
            this.inventoryService = inventoryService;
            log.info("OrderService 构造完成");
        }
        
        /**
         * 创建订单 - 会被AOP拦截
         * 面试问题2: 这个方法会被AOP拦截几次？为什么？
         */
        @TrackExecutionTime
        @ValidateOrder
        public String createOrder(String productId, int quantity) {
            log.info("开始创建订单: productId={}, quantity={}", productId, quantity);
            
            // 检查库存（会调用到InventoryService，可能触发循环调用）
            boolean hasStock = inventoryService.checkStock(productId, quantity);
            
            if (hasStock) {
                // 模拟订单创建逻辑
                String orderId = "ORDER_" + System.currentTimeMillis();
                log.info("订单创建成功: orderId={}", orderId);
                
                // 通知库存服务更新库存
                inventoryService.reserveStock(productId, quantity, orderId);
                
                return orderId;
            } else {
                throw new RuntimeException("库存不足");
            }
        }
        
        /**
         * 取消订单
         */
        @TrackExecutionTime
        public void cancelOrder(String orderId) {
            log.info("取消订单: orderId={}", orderId);
            // 调用库存服务释放库存
            inventoryService.releaseStock(orderId);
        }
        
        /**
         * 内部方法调用 - 测试AOP的自调用问题
         * 面试问题3: 这个方法会被AOP拦截吗？为什么？
         */
        @TrackExecutionTime
        public void internalMethod() {
            log.info("内部方法调用");
        }
        
        public void testInternalCall() {
            log.info("测试内部方法调用");
            // 直接调用同一个类的方法，不会被AOP拦截
            internalMethod();
            
            // 解决方案：通过Spring容器获取代理对象
            // ((OrderService) AopContext.currentProxy()).internalMethod();
        }
    }

    /**
     * 业务服务B - 库存服务
     * 依赖于OrderService来处理订单相关逻辑
     */
    @Service
    public static class InventoryService {
        private static final Logger log = LoggerFactory.getLogger(InventoryService.class);
        
        private final OrderService orderService;
        
        // 面试问题4: 如果这里不使用@Lazy会发生什么？
        // 答案：会导致循环依赖异常，因为两个Service都使用构造器注入
        @Autowired
        public InventoryService(@Lazy OrderService orderService) {
            this.orderService = orderService;
            log.info("InventoryService 构造完成");
        }
        
        /**
         * 检查库存
         */
        @TrackExecutionTime
        @CacheResult
        public boolean checkStock(String productId, int quantity) {
            log.info("检查库存: productId={}, quantity={}", productId, quantity);
            
            // 模拟库存检查逻辑
            // 假设商品ID以"STOCK_"开头的有库存
            boolean hasStock = productId.startsWith("STOCK_") && quantity <= 100;
            log.info("库存检查结果: hasStock={}", hasStock);
            
            return hasStock;
        }
        
        /**
         * 预留库存
         */
        @TrackExecutionTime
        public void reserveStock(String productId, int quantity, String orderId) {
            log.info("预留库存: productId={}, quantity={}, orderId={}", productId, quantity, orderId);
            
            // 模拟库存预留逻辑
            if (quantity > 50) {
                log.info("大批量订单，需要特殊处理");
                // 这里可能会回调OrderService进行特殊处理
                // orderService.handleLargeOrder(orderId);
            }
        }
        
        /**
         * 释放库存
         */
        @TrackExecutionTime
        public void releaseStock(String orderId) {
            log.info("释放库存: orderId={}", orderId);
            // 模拟库存释放逻辑
        }
    }

    // ================================ AOP相关注解和切面 ================================

    /**
     * 自定义注解 - 执行时间跟踪
     */
    @Target({java.lang.annotation.ElementType.METHOD})
    @Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    public @interface TrackExecutionTime {
        String value() default "";
    }

    /**
     * 自定义注解 - 订单验证
     */
    @Target({java.lang.annotation.ElementType.METHOD})
    @Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    public @interface ValidateOrder {
    }

    /**
     * 自定义注解 - 缓存结果
     */
    @Target({java.lang.annotation.ElementType.METHOD})
    @Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    public @interface CacheResult {
        int ttl() default 300; // 缓存时间，秒
    }

    /**
     * 执行时间跟踪切面
     * 面试问题5: 这个切面的执行顺序是什么？如何控制多个切面的执行顺序？
     */
    @Aspect
    @Component
    @org.springframework.core.annotation.Order(1)
    public static class ExecutionTimeAspect {
        private static final Logger log = LoggerFactory.getLogger(ExecutionTimeAspect.class);

        /**
         * 环绕通知 - 记录方法执行时间
         */
        @Around("@annotation(trackExecutionTime)")
        public Object trackTime(ProceedingJoinPoint joinPoint, TrackExecutionTime trackExecutionTime) throws Throwable {
            String methodName = joinPoint.getSignature().toShortString();
            long startTime = System.currentTimeMillis();
            
            log.info("方法开始执行: {}", methodName);
            
            try {
                Object result = joinPoint.proceed();
                long executionTime = System.currentTimeMillis() - startTime;
                log.info("方法执行完成: {} - 耗时: {}ms", methodName, executionTime);
                
                // 面试问题6: 如果执行时间超过阈值，如何发送告警？
                if (executionTime > 1000) {
                    log.warn("方法执行时间过长: {} - {}ms", methodName, executionTime);
                    // 可以在这里发送告警或记录监控指标
                }
                
                return result;
                
            } catch (Exception e) {
                long executionTime = System.currentTimeMillis() - startTime;
                log.error("方法执行异常: {} - 耗时: {}ms, 异常: {}", methodName, executionTime, e.getMessage());
                throw e;
            }
        }

        /**
         * 前置通知 - 记录方法调用
         */
        @Before("execution(* com.ronin.interview.CircularDependencyAOPExample.*Service.*(..))")
        public void logMethodCall(JoinPoint joinPoint) {
            String className = joinPoint.getTarget().getClass().getSimpleName();
            String methodName = joinPoint.getSignature().getName();
            Object[] args = joinPoint.getArgs();
            
            log.info("AOP前置通知 - {}#{} 被调用, 参数: {}", className, methodName, args);
        }

        /**
         * 后置通知 - 记录方法返回
         */
        @AfterReturning(pointcut = "execution(* com.ronin.interview.CircularDependencyAOPExample.*Service.*(..))", 
                       returning = "result")
        public void logMethodReturn(JoinPoint joinPoint, Object result) {
            String className = joinPoint.getTarget().getClass().getSimpleName();
            String methodName = joinPoint.getSignature().getName();
            
            log.info("AOP后置通知 - {}#{} 执行完成, 返回值: {}", className, methodName, result);
        }

        /**
         * 异常通知 - 记录方法异常
         */
        @AfterThrowing(pointcut = "execution(* com.ronin.interview.CircularDependencyAOPExample.*Service.*(..))", 
                      throwing = "ex")
        public void logMethodException(JoinPoint joinPoint, Exception ex) {
            String className = joinPoint.getTarget().getClass().getSimpleName();
            String methodName = joinPoint.getSignature().getName();
            
            log.error("AOP异常通知 - {}#{} 执行异常: {}", className, methodName, ex.getMessage());
        }
    }

    /**
     * 订单验证切面
     */
    @Aspect
    @Component
    @org.springframework.core.annotation.Order(2)
    public static class OrderValidationAspect {
        private static final Logger log = LoggerFactory.getLogger(OrderValidationAspect.class);

        @Before("@annotation(validateOrder)")
        public void validateOrder(JoinPoint joinPoint, ValidateOrder validateOrder) {
            Object[] args = joinPoint.getArgs();
            
            if (args.length >= 2) {
                String productId = (String) args[0];
                Integer quantity = (Integer) args[1];
                
                // 订单验证逻辑
                if (productId == null || productId.trim().isEmpty()) {
                    throw new IllegalArgumentException("商品ID不能为空");
                }
                
                if (quantity == null || quantity <= 0) {
                    throw new IllegalArgumentException("商品数量必须大于0");
                }
                
                if (quantity > 1000) {
                    throw new IllegalArgumentException("单次订单数量不能超过1000");
                }
                
                log.info("订单验证通过: productId={}, quantity={}", productId, quantity);
            }
        }
    }

    /**
     * 缓存切面 - 模拟缓存实现
     */
    @Aspect
    @Component
    @org.springframework.core.annotation.Order(3)
    public static class CacheAspect {
        private static final Logger log = LoggerFactory.getLogger(CacheAspect.class);
        
        // 简单的内存缓存实现
        private final java.util.Map<String, CacheEntry> cache = new java.util.concurrent.ConcurrentHashMap<>();

        @Around("@annotation(cacheResult)")
        public Object cacheResult(ProceedingJoinPoint joinPoint, CacheResult cacheResult) throws Throwable {
            String methodName = joinPoint.getSignature().toShortString();
            String cacheKey = generateCacheKey(methodName, joinPoint.getArgs());
            
            // 检查缓存
            CacheEntry entry = cache.get(cacheKey);
            if (entry != null && !entry.isExpired()) {
                log.info("缓存命中: {}", cacheKey);
                return entry.getValue();
            }
            
            // 执行方法
            log.info("缓存未命中，执行方法: {}", methodName);
            Object result = joinPoint.proceed();
            
            // 存入缓存
            cache.put(cacheKey, new CacheEntry(result, System.currentTimeMillis() + cacheResult.ttl() * 1000));
            log.info("结果已缓存: {}", cacheKey);
            
            return result;
        }
        
        private String generateCacheKey(String methodName, Object[] args) {
            StringBuilder sb = new StringBuilder(methodName);
            for (Object arg : args) {
                sb.append(":").append(arg);
            }
            return sb.toString();
        }
        
        /**
         * 缓存条目
         */
        private static class CacheEntry {
            private final Object value;
            private final long expireTime;
            
            public CacheEntry(Object value, long expireTime) {
                this.value = value;
                this.expireTime = expireTime;
            }
            
            public Object getValue() {
                return value;
            }
            
            public boolean isExpired() {
                return System.currentTimeMillis() > expireTime;
            }
        }
    }

    // ================================ 面试题和测试用例 ================================

    /**
     * 测试控制器 - 用于演示循环依赖和AOP的工作原理
     */
    @Component
    public static class InterviewTestCase {
        private static final Logger log = LoggerFactory.getLogger(InterviewTestCase.class);
        
        @Autowired
        private OrderService orderService;
        
        @Autowired
        private InventoryService inventoryService;
        
        /**
         * 测试正常流程
         */
        public void testNormalFlow() {
            log.info("========== 测试正常流程 ==========");
            
            try {
                // 测试有库存的商品
                String orderId = orderService.createOrder("STOCK_PRODUCT_001", 10);
                log.info("订单创建成功: {}", orderId);
                
                // 测试取消订单
                orderService.cancelOrder(orderId);
                log.info("订单取消成功");
                
            } catch (Exception e) {
                log.error("测试失败", e);
            }
        }
        
        /**
         * 测试异常流程
         */
        public void testExceptionFlow() {
            log.info("========== 测试异常流程 ==========");
            
            try {
                // 测试无库存的商品
                orderService.createOrder("NOSTOCK_PRODUCT_001", 10);
            } catch (Exception e) {
                log.error("预期异常: {}", e.getMessage());
            }
            
            try {
                // 测试参数验证
                orderService.createOrder("", -1);
            } catch (Exception e) {
                log.error("预期异常: {}", e.getMessage());
            }
        }
        
        /**
         * 测试缓存功能
         */
        public void testCacheFunction() {
            log.info("========== 测试缓存功能 ==========");
            
            // 第一次调用，会执行方法并缓存结果
            inventoryService.checkStock("STOCK_CACHE_TEST", 5);
            
            // 第二次调用，应该从缓存中获取结果
            inventoryService.checkStock("STOCK_CACHE_TEST", 5);
        }
        
        /**
         * 测试内部方法调用
         */
        public void testInternalMethodCall() {
            log.info("========== 测试内部方法调用 ==========");
            
            // 这个调用不会触发AOP，因为是内部调用
            orderService.testInternalCall();
        }
    }
}

/*
面试问题总结：

1. **循环依赖问题**：
   Q: Spring如何解决循环依赖？什么情况下无法解决？
   A: Spring通过三级缓存解决循环依赖。构造器循环依赖无法解决，需要@Lazy。

2. **AOP代理机制**：
   Q: AOP如何创建代理？什么时候使用JDK代理，什么时候使用CGLIB？
   A: 有接口时用JDK动态代理，无接口时用CGLIB。代理对象在Bean初始化后创建。

3. **AOP执行顺序**：
   Q: 多个切面的执行顺序如何控制？
   A: 使用@Order注解或实现Ordered接口控制顺序。

4. **自调用问题**：
   Q: 为什么同一个类中的方法调用不会被AOP拦截？
   A: 因为调用的是原始对象而非代理对象。可通过AopContext.currentProxy()获取代理对象。

5. **性能考虑**：
   Q: AOP对性能有什么影响？如何优化？
   A: 代理创建和方法拦截有性能开销。可通过减少切面数量、优化切点表达式来提升性能。

6. **实际应用**：
   Q: 在实际项目中如何避免循环依赖？
   A: 合理设计架构、使用事件驱动、延迟加载等方式避免循环依赖。

7. **调试技巧**：
   Q: 如何调试AOP不生效的问题？
   A: 检查代理创建、切点表达式、方法调用方式等。
*/