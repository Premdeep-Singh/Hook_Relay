package com.hookrelay.scheduler;

import com.hookrelay.repository.EventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
public class RecoveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecoveryScheduler.class);

    private final EventRepository eventRepository;

    public RecoveryScheduler(EventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    @Scheduled(fixedDelayString = "${hookrelay.worker.recovery-interval-ms:15000}")
    @Transactional
    public void recoverStaleAndExpiredEvents() {
        Instant now = Instant.now();

        int expiredQueued = eventRepository.expireQueuedEvents(now);
        int exhaustedLeases = eventRepository.moveExhaustedExpiredLeasesToDeadLetter(now);
        int recoveredLeases = eventRepository.recoverExpiredLeases(now);

        if (expiredQueued > 0 || exhaustedLeases > 0 || recoveredLeases > 0) {
            log.info("Recovery sweep: expiredQueued={}, exhaustedLeasesToDlq={}, recoveredLeases={}",
                    expiredQueued, exhaustedLeases, recoveredLeases);
        }
    }
}
