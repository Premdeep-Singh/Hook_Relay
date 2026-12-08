package com.hookrelay.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
public class ExecutorConfig {

    @Bean(name = "deliveryExecutorService")
    public ExecutorService deliveryExecutorService(HookRelayProperties properties) {
        int workerCount = properties.getWorker().getCount();
        ThreadFactory threadFactory = new ThreadFactory() {
            private final AtomicInteger counter = new AtomicInteger(1);

            @Override
            public Thread newThread(Runnable r) {
                Thread thread = new Thread(r, "hookrelay-delivery-" + counter.getAndIncrement());
                thread.setDaemon(false);
                return thread;
            }
        };

        return new ThreadPoolExecutor(
                workerCount,
                workerCount,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(workerCount * 2),
                threadFactory,
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
    }
}
