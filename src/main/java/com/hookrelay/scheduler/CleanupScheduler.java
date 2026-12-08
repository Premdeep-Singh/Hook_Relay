package com.hookrelay.scheduler;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.repository.EventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
public class CleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(CleanupScheduler.class);

    private final EventRepository eventRepository;
    private final HookRelayProperties properties;

    public CleanupScheduler(EventRepository eventRepository, HookRelayProperties properties) {
        this.eventRepository = eventRepository;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${hookrelay.worker.cleanup-interval-ms:3600000}")
    @Transactional
    public void cleanupExpiredHistory() {
        Instant now = Instant.now();
        Instant deliveredCutoff = now.minus(properties.getRetention().getCompletedDays(), ChronoUnit.DAYS);
        Instant dlqCutoff = now.minus(properties.getRetention().getDeadLetterDays(), ChronoUnit.DAYS);

        int deletedDelivered = eventRepository.deleteDeliveredBefore(deliveredCutoff);
        int deletedDlq = eventRepository.deleteDeadLetterBefore(dlqCutoff);

        if (deletedDelivered > 0 || deletedDlq > 0) {
            log.info("Cleanup sweep removed {} delivered event(s) and {} dead-letter event(s)",
                    deletedDelivered, deletedDlq);
        }
    }
}
