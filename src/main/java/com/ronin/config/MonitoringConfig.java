package com.ronin.config;

import com.ronin.health.SystemHealthIndicator;
import com.ronin.monitoring.BusinessMetricsCollector;
import com.ronin.monitoring.PerformanceMetricsCollector;
import com.ronin.monitoring.TaskExecutionMonitor;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.annotation.PostConstruct;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;

/**
 * 监控配置类
 * 统一配置所有监控相关组件
 */
@Configuration
@EnableAsync
@EnableScheduling
@EnableAspectJAutoProxy
@ConditionalOnProperty(name = "monitoring.enabled", havingValue = "true", matchIfMissing = true)
public class MonitoringConfig {

    @Autowired
    private PerformanceMetricsCollector performanceMetricsCollector;

    @Autowired
    private BusinessMetricsCollector businessMetricsCollector;

    @Autowired
    private TaskExecutionMonitor taskExecutionMonitor;

    @Autowired
    private SystemHealthIndicator systemHealthIndicator;

    /**
     * 初始化监控组件
     */
    @PostConstruct
    public void initializeMonitoring() {
        try {
            // 初始化业务指标
            businessMetricsCollector.initializeMetrics();
            
            // 设置MDC实例ID
            String instanceId = generateInstanceId();
            MDC.put("instanceId", instanceId);
            
            log.info("监控系统初始化完成: instanceId={}", instanceId);
            
        } catch (Exception e) {
            log.error("监控系统初始化失败", e);
        }
    }

    /**
     * 自定义MeterRegistry配置
     */
    @Bean
    public MeterRegistryCustomizer<MeterRegistry> meterRegistryCustomizer() {
        return registry -> {
            // 注册性能指标收集器
            performanceMetricsCollector.bindTo(registry);
            
            // 添加公共标签
            registry.config().commonTags(
                "application", "file-analysis-system",
                "version", "1.0.0",
                "instance", getInstanceId()
            );
        };
    }

    /**
     * MDC追踪过滤器
     * 为每个HTTP请求添加traceId
     */
    @Bean
    public OncePerRequestFilter mdcTraceFilter() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, 
                                          HttpServletResponse response, 
                                          FilterChain filterChain) throws ServletException, IOException {
                
                String traceId = request.getHeader("X-Trace-Id");
                if (traceId == null || traceId.isEmpty()) {
                    traceId = UUID.randomUUID().toString().replace("-", "");
                }
                
                // 设置MDC
                MDC.put("traceId", traceId);
                
                // 添加到响应头
                response.setHeader("X-Trace-Id", traceId);
                
                try {
                    filterChain.doFilter(request, response);
                } finally {
                    // 清理MDC
                    MDC.clear();
                }
            }
        };
    }

    /**
     * 生成实例ID
     */
    private String generateInstanceId() {
        try {
            String hostName = java.net.InetAddress.getLocalHost().getHostName();
            String port = System.getProperty("server.port", "8080");
            return hostName + ":" + port;
        } catch (Exception e) {
            return "instance-" + UUID.randomUUID().toString().substring(0, 8);
        }
    }

    /**
     * 获取实例ID
     */
    private String getInstanceId() {
        String instanceId = MDC.get("instanceId");
        return instanceId != null ? instanceId : generateInstanceId();
    }

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MonitoringConfig.class);
}