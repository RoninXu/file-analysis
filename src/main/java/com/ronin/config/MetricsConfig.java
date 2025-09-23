package com.ronin.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.prometheus.PrometheusConfig;
import io.micrometer.prometheus.PrometheusMeterRegistry;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.boot.actuate.metrics.MetricsEndpoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 应用性能监控配置
 * 集成Micrometer + Prometheus实现APM
 */
@Configuration
public class MetricsConfig {

    /**
     * Prometheus监控注册表
     */
    @Bean
    public PrometheusMeterRegistry prometheusMeterRegistry() {
        return new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    }

    /**
     * 自定义指标注册配置
     */
    @Bean
    public MeterRegistryCustomizer<MeterRegistry> meterRegistryCustomizer() {
        return registry -> {
            // 添加公共标签
            registry.config()
                .commonTags(
                    "application", "file-analysis-system",
                    "version", "1.0.0"
                )
                // 设置指标过滤器
                .meterFilter(MeterFilter.deny(id -> {
                    String name = id.getName();
                    // 过滤掉一些不需要的指标
                    return name.startsWith("jvm.gc.overhead") ||
                           name.startsWith("process.files");
                }))
                // 设置指标命名规范
                .meterFilter(MeterFilter.renameTag("method", "http_method"))
                .meterFilter(MeterFilter.renameTag("status", "http_status"));
        };
    }

    /**
     * 自定义指标端点
     */
    @Bean
    public MetricsEndpoint customMetricsEndpoint(MeterRegistry meterRegistry) {
        return new MetricsEndpoint(meterRegistry);
    }
}