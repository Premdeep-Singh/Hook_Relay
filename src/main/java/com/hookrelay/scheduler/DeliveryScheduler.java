package com.hookrelay.scheduler;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.worker.WorkerManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class DeliveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(DeliveryScheduler.class);

    private final EventRepository eventRepository;
    private final WorkerManager workerManager;
    private final HookRelayProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final String instanceId = UUID.randomUUID().toString().substring(0, 8);

    public DeliveryScheduler(
            EventRepository eventRepository,
            WorkerManager workerManager,
            HookRelayProperties properties,
            TransactionTemplate transactionTemplate
    ) {
        this.eventRepository = eventRepository;
        this.workerManager = workerManager;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
    }

    @Scheduled(fixedDelayString = "${hookrelay.worker.poll-interval-ms:1000}")
    public void pollAndDispatch() {
        int capacity = workerManager.availableCapacity();
        if (capacity <= 0) {
            return;
        }

        String claimToken = instanceId + ":" + UUID.randomUUID();
        Instant now = Instant.now();
        Instant leaseExpiresAt = now.plusSeconds(properties.getWorker().getLeaseSeconds());

        List<WebhookEvent> claimed = transactionTemplate.execute(
                status -> eventRepository.claimEligibleEvents(claimToken, now, leaseExpiresAt, capacity)
        );

        if (claimed == null || claimed.isEmpty()) {
            return;
        }

        log.debug("Claimed {} event(s) with token {}", claimed.size(), claimToken);
        for (WebhookEvent event : claimed) {
            boolean dispatched = workerManager.dispatch(event, claimToken);
            if (!dispatched) {
                log.warn("Unable to dispatch claimed event {} (worker pool saturated or shutting down); lease will expire for recovery",
                        event.getId());
            }
        }
    }
}
