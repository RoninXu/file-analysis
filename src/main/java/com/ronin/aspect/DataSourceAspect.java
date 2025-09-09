package com.ronin.aspect;

import com.ronin.annotation.DataSource;
import com.ronin.config.DataSourceContextHolder;
import com.ronin.config.DataSourceType;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

@Aspect
@Component
public class DataSourceAspect {
    
    private static final Logger log = LoggerFactory.getLogger(DataSourceAspect.class);
    
    @Pointcut("@annotation(com.ronin.annotation.DataSource) || @within(com.ronin.annotation.DataSource)")
    public void dataSourcePointCut() {}
    
    @Around("dataSourcePointCut()")
    public Object around(ProceedingJoinPoint point) throws Throwable {
        DataSourceType originalDataSource = DataSourceContextHolder.getDataSourceType();
        
        try {
            DataSource dataSource = getDataSource(point);
            if (dataSource != null) {
                DataSourceContextHolder.setDataSourceType(dataSource.value());
            }
            
            return point.proceed();
            
        } finally {
            // 恢复原始数据源
            DataSourceContextHolder.setDataSourceType(originalDataSource);
        }
    }
    
    private DataSource getDataSource(ProceedingJoinPoint point) {
        MethodSignature signature = (MethodSignature) point.getSignature();
        Method method = signature.getMethod();
        
        // 先检查方法级别的注解
        DataSource dataSource = method.getAnnotation(DataSource.class);
        if (dataSource != null) {
            return dataSource;
        }
        
        // 再检查类级别的注解
        return point.getTarget().getClass().getAnnotation(DataSource.class);
    }
}