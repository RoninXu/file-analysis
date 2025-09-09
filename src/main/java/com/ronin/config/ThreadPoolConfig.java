package com.ronin.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Configuration
public class ThreadPoolConfig {

    @Value("${business.thread-pool.core-size:10}")
    private int corePoolSize;

    @Value("${business.thread-pool.max-size:50}")
    private int maximumPoolSize;

    @Value("${business.thread-pool.keep-alive:60}")
    private long keepAliveTime;

    @Value("${business.thread-pool.queue-capacity:1000}")
    private int queueCapacity;

    @Bean("processingExecutor")
    public ThreadPoolExecutor processingExecutor() {
        return new ThreadPoolExecutor(
                corePoolSize,
                maximumPoolSize,
                keepAliveTime,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCapacity),
                r -> new Thread(r, "data-processing-" + System.nanoTime()),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
    }
}