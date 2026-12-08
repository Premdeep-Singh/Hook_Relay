package com.hookrelay.service;

import com.hookrelay.dto.response.StatsResponse;
import com.hookrelay.model.EventStatus;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.repository.RelayRepository;
import com.hookrelay.worker.WorkerManager;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class StatsService {

    private static final List<EventStatus> QUEUE_STATUSES = List.of(
            EventStatus.PENDING,
            EventStatus.PROCESSING,
            EventStatus.RETRY_SCHEDULED
    );

    private final RelayRepository relayRepository;
    private final EventRepository eventRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final WorkerManager workerManager;

    public StatsService(
            RelayRepository relayRepository,
            EventRepository eventRepository,
            DeliveryAttemptRepository deliveryAttemptRepository,
            WorkerManager workerManager,
            MeterRegistry meterRegistry
    ) {
        this.relayRepository = relayRepository;
        this.eventRepository = eventRepository;
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.workerManager = workerManager;

        Gauge.builder("hookrelay.queue.depth", eventRepository, repo -> repo.countByStatusIn(QUEUE_STATUSES))
                .description("Current number of queued/in-flight webhook events")
                .register(meterRegistry);
        Gauge.builder("hookrelay.dlq.depth", eventRepository, repo -> repo.countByStatus(EventStatus.DEAD_LETTER))
                .description("Current number of Dead Letter Queue events")
                .register(meterRegistry);
        Gauge.builder("hookrelay.workers.active", workerManager, WorkerManager::getActiveWorkers)
                .description("Number of delivery workers currently executing")
                .register(meterRegistry);
    }

    @Transactional(readOnly = true)
    public StatsResponse getStats() {
        long totalRelays = relayRepository.count();
        long activeRelays = relayRepository.countByEnabledTrue();

        long totalEvents = eventRepository.count();
        long pendingEvents = eventRepository.countByStatus(EventStatus.PENDING);
        long processingEvents = eventRepository.countByStatus(EventStatus.PROCESSING);
        long retryScheduledEvents = eventRepository.countByStatus(EventStatus.RETRY_SCHEDULED);
        long deliveredEvents = eventRepository.countByStatus(EventStatus.DELIVERED);
        long deadLetterEvents = eventRepository.countByStatus(EventStatus.DEAD_LETTER);
        long queueDepth = pendingEvents + processingEvents + retryScheduledEvents;

        long successfulAttempts = deliveryAttemptRepository.countBySuccessfulTrue();
        long failedAttempts = deliveryAttemptRepository.countBySuccessfulFalse();
        long totalAttempts = successfulAttempts + failedAttempts;

        long terminalEvents = deliveredEvents + deadLetterEvents;
        double successRate = terminalEvents == 0
                ? 100.0
                : Math.round(((double) deliveredEvents / terminalEvents) * 10000.0) / 100.0;

        return new StatsResponse(
                totalRelays,
                activeRelays,
                totalEvents,
                pendingEvents,
                processingEvents,
                retryScheduledEvents,
                deliveredEvents,
                deadLetterEvents,
                queueDepth,
                totalAttempts,
                successfulAttempts,
                failedAttempts,
                successRate,
                workerManager.getActiveWorkers(),
                workerManager.getWorkerPoolSize()
        );
    }
}
