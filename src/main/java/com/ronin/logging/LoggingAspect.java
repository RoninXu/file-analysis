package com.ronin.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 日志切面
 * 自动为方法调用添加结构化日志
 */
@Aspect
@Component
public class LoggingAspect {

    @Autowired
    private StructuredLogger structuredLogger;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * Controller层方法切点
     */
    @Pointcut("execution(* com.ronin.controller..*(..))")
    public void controllerMethods() {}

    /**
     * Service层方法切点
     */
    @Pointcut("execution(* com.ronin.service..*(..))")
    public void serviceMethods() {}

    /**
     * Mapper层方法切点
     */
    @Pointcut("execution(* com.ronin.mapper..*(..))")
    public void mapperMethods() {}

    /**
     * Consumer层方法切点
     */
    @Pointcut("execution(* com.ronin.consumer..*(..))")
    public void consumerMethods() {}

    /**
     * Controller方法环绕通知
     */
    @Around("controllerMethods()")
    public Object logControllerMethods(ProceedingJoinPoint joinPoint) throws Throwable {
        return logMethodExecution(joinPoint, "API");
    }

    /**
     * Service方法环绕通知
     */
    @Around("serviceMethods()")
    public Object logServiceMethods(ProceedingJoinPoint joinPoint) throws Throwable {
        return logMethodExecution(joinPoint, "SERVICE");
    }

    /**
     * Mapper方法环绕通知
     */
    @Around("mapperMethods()")
    public Object logMapperMethods(ProceedingJoinPoint joinPoint) throws Throwable {
        return logMethodExecution(joinPoint, "DATABASE");
    }

    /**
     * Consumer方法环绕通知
     */
    @Around("consumerMethods()")
    public Object logConsumerMethods(ProceedingJoinPoint joinPoint) throws Throwable {
        return logMethodExecution(joinPoint, "MQ");
    }

    /**
     * 通用方法执行日志记录
     */
    private Object logMethodExecution(ProceedingJoinPoint joinPoint, String layer) throws Throwable {
        String className = joinPoint.getTarget().getClass().getSimpleName();
        String methodName = joinPoint.getSignature().getName();
        String operation = className + "." + methodName;
        
        // 设置traceId（如果还没有的话）
        ensureTraceId();
        
        Map<String, Object> methodContext = new HashMap<>();
        methodContext.put("layer", layer);
        methodContext.put("className", className);
        methodContext.put("methodName", methodName);
        methodContext.put("arguments", getArgumentsInfo(joinPoint));
        
        // 对于API层，添加请求信息
        if ("API".equals(layer)) {
            addRequestInfo(methodContext);
        }
        
        long startTime = System.currentTimeMillis();
        
        try {
            // 记录方法开始
            structuredLogger.logBusiness(operation + "_start", 
                    String.format("开始执行: %s", operation), methodContext);
            
            // 执行方法
            Object result = joinPoint.proceed();
            
            long executionTime = System.currentTimeMillis() - startTime;
            
            // 记录方法成功完成
            Map<String, Object> successContext = new HashMap<>(methodContext);
            successContext.put("executionTime", executionTime);
            successContext.put("success", true);
            
            if ("API".equals(layer)) {
                addResponseInfo(successContext, result);
                structuredLogger.logApiAccess(
                        (String) methodContext.get("httpMethod"),
                        (String) methodContext.get("requestPath"),
                        (String) methodContext.get("userAgent"),
                        executionTime,
                        200, // 假设成功返回200
                        methodContext
                );
            } else {
                structuredLogger.logPerformance(operation, executionTime, successContext);
            }
            
            return result;
            
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            
            // 记录方法执行失败
            Map<String, Object> errorContext = new HashMap<>(methodContext);
            errorContext.put("executionTime", executionTime);
            errorContext.put("success", false);
            
            structuredLogger.logError(operation, 
                    String.format("方法执行失败: %s", operation), e, errorContext);
            
            throw e;
        }
    }

    /**
     * 确保有traceId
     */
    private void ensureTraceId() {
        if (MDC.get("traceId") == null) {
            MDC.put("traceId", UUID.randomUUID().toString().replace("-", ""));
        }
    }

    /**
     * 获取方法参数信息
     */
    private Map<String, Object> getArgumentsInfo(JoinPoint joinPoint) {
        Map<String, Object> argsInfo = new HashMap<>();
        Object[] args = joinPoint.getArgs();
        String[] paramNames = getParameterNames(joinPoint);
        
        if (args != null && paramNames != null) {
            for (int i = 0; i < Math.min(args.length, paramNames.length); i++) {
                Object arg = args[i];
                if (arg != null) {
                    // 避免记录敏感信息
                    if (isSensitiveParameter(paramNames[i], arg)) {
                        argsInfo.put(paramNames[i], "[SENSITIVE]");
                    } else if (isComplexObject(arg)) {
                        argsInfo.put(paramNames[i], arg.getClass().getSimpleName());
                    } else {
                        argsInfo.put(paramNames[i], arg.toString());
                    }
                }
            }
        }
        
        return argsInfo;
    }

    /**
     * 获取参数名称（简化实现）
     */
    private String[] getParameterNames(JoinPoint joinPoint) {
        int argCount = joinPoint.getArgs().length;
        String[] paramNames = new String[argCount];
        for (int i = 0; i < argCount; i++) {
            paramNames[i] = "arg" + i;
        }
        return paramNames;
    }

    /**
     * 判断是否是敏感参数
     */
    private boolean isSensitiveParameter(String paramName, Object value) {
        String lowerParamName = paramName.toLowerCase();
        return lowerParamName.contains("password") ||
               lowerParamName.contains("token") ||
               lowerParamName.contains("secret") ||
               lowerParamName.contains("key");
    }

    /**
     * 判断是否是复杂对象
     */
    private boolean isComplexObject(Object obj) {
        return !(obj instanceof String || 
                obj instanceof Number || 
                obj instanceof Boolean || 
                obj instanceof Character ||
                obj.getClass().isPrimitive());
    }

    /**
     * 添加HTTP请求信息
     */
    private void addRequestInfo(Map<String, Object> context) {
        try {
            ServletRequestAttributes requestAttributes = 
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            
            if (requestAttributes != null) {
                HttpServletRequest request = requestAttributes.getRequest();
                context.put("httpMethod", request.getMethod());
                context.put("requestPath", request.getRequestURI());
                context.put("remoteAddr", getClientIpAddress(request));
                context.put("userAgent", request.getHeader("User-Agent"));
                context.put("contentType", request.getContentType());
                
                // 添加查询参数（不包含敏感信息）
                Map<String, String> queryParams = new HashMap<>();
                request.getParameterMap().forEach((key, values) -> {
                    if (!isSensitiveParameter(key, values)) {
                        queryParams.put(key, String.join(",", values));
                    }
                });
                context.put("queryParams", queryParams);
            }
        } catch (Exception e) {
            // 忽略获取请求信息时的异常
        }
    }

    /**
     * 添加HTTP响应信息
     */
    private void addResponseInfo(Map<String, Object> context, Object result) {
        if (result != null) {
            context.put("responseType", result.getClass().getSimpleName());
            // 可以添加更多响应信息，但要注意不要记录敏感数据
        }
    }

    /**
     * 获取客户端真实IP地址
     */
    private String getClientIpAddress(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return xForwardedFor.split(",")[0].trim();
        }
        
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isEmpty()) {
            return xRealIp;
        }
        
        return request.getRemoteAddr();
    }

    /**
     * 异常后置通知
     */
    @AfterThrowing(pointcut = "controllerMethods() || serviceMethods() || mapperMethods() || consumerMethods()", 
                   throwing = "exception")
    public void logException(JoinPoint joinPoint, Exception exception) {
        String className = joinPoint.getTarget().getClass().getSimpleName();
        String methodName = joinPoint.getSignature().getName();
        String operation = className + "." + methodName;
        
        Map<String, Object> errorContext = new HashMap<>();
        errorContext.put("className", className);
        errorContext.put("methodName", methodName);
        errorContext.put("arguments", getArgumentsInfo(joinPoint));
        
        structuredLogger.logError(operation, 
                String.format("方法执行异常: %s", operation), exception, errorContext);
    }
}