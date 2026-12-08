package com.hookrelay.worker;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.service.DeliveryService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class WorkerManager {

    private static final Logger log = LoggerFactory.getLogger(WorkerManager.class);

    private final ExecutorService deliveryExecutorService;
    private final DeliveryService deliveryService;
    private final HookRelayProperties properties;
    private final Semaphore capacitySemaphore;
    private final AtomicInteger activeWorkers = new AtomicInteger(0);
    private final AtomicBoolean acceptingWork = new AtomicBoolean(true);
    private final int workerPoolSize;

    public WorkerManager(
            @Qualifier("deliveryExecutorService") ExecutorService deliveryExecutorService,
            DeliveryService deliveryService,
            HookRelayProperties properties
    ) {
        this.deliveryExecutorService = deliveryExecutorService;
        this.deliveryService = deliveryService;
        this.properties = properties;
        this.workerPoolSize = properties.getWorker().getCount();
        this.capacitySemaphore = new Semaphore(this.workerPoolSize);
    }

    public boolean isAcceptingWork() {
        return acceptingWork.get() && !deliveryExecutorService.isShutdown();
    }

    public int availableCapacity() {
        if (!isAcceptingWork()) {
            return 0;
        }
        return capacitySemaphore.availablePermits();
    }

    public int getActiveWorkers() {
        return activeWorkers.get();
    }

    public int getWorkerPoolSize() {
        return workerPoolSize;
    }

    public boolean dispatch(WebhookEvent event, String claimToken) {
        if (!isAcceptingWork()) {
            return false;
        }
        if (!capacitySemaphore.tryAcquire()) {
            return false;
        }

        activeWorkers.incrementAndGet();
        DeliveryWorker worker = new DeliveryWorker(
                event,
                claimToken,
                deliveryService,
                () -> {
                    activeWorkers.decrementAndGet();
                    capacitySemaphore.release();
                }
        );

        try {
            deliveryExecutorService.execute(worker);
            return true;
        } catch (RejectedExecutionException ex) {
            activeWorkers.decrementAndGet();
            capacitySemaphore.release();
            log.warn("Rejected delivery task for event {} during shutdown", event.getId());
            return false;
        }
    }

    @PreDestroy
    public void shutdown() {
        acceptingWork.set(false);
        log.info("Initiating graceful shutdown of delivery worker pool (active={})", activeWorkers.get());
        deliveryExecutorService.shutdown();
        try {
            int awaitSeconds = properties.getWorker().getShutdownAwaitSeconds();
            if (!deliveryExecutorService.awaitTermination(awaitSeconds, TimeUnit.SECONDS)) {
                log.warn("Delivery worker pool did not terminate within {}s; forcing shutdown", awaitSeconds);
                deliveryExecutorService.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            deliveryExecutorService.shutdownNow();
        }
    }
}
