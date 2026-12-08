package com.hookrelay.service;

import com.hookrelay.dto.response.EventSummaryResponse;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.Relay;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.repository.RelayRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.UUID;

@Service
public class DeadLetterService {

    private final EventRepository eventRepository;
    private final RelayRepository relayRepository;
    private final EventService eventService;

    public DeadLetterService(
            EventRepository eventRepository,
            RelayRepository relayRepository,
            EventService eventService
    ) {
        this.eventRepository = eventRepository;
        this.relayRepository = relayRepository;
        this.eventService = eventService;
    }

    @Transactional(readOnly = true)
    public Page<EventSummaryResponse> listDeadLetterEvents(
            UUID relayId,
            Instant from,
            Instant to,
            Pageable pageable
    ) {
        return listDeadLetterEvents(relayId, from, to, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<EventSummaryResponse> listDeadLetterEvents(
            UUID relayId,
            Instant from,
            Instant to,
            String search,
            Pageable pageable
    ) {
        return eventService.listEvents(relayId, EventStatus.DEAD_LETTER, from, to, search, pageable);
    }

    @Transactional
    public EventSummaryResponse replayEvent(UUID deadLetterEventId) {
        WebhookEvent original = eventService.findEventEntity(deadLetterEventId);
        if (original.getStatus() != EventStatus.DEAD_LETTER) {
            throw new BadRequestException("Only DEAD_LETTER events can be replayed");
        }

        Optional<Relay> relayOpt = relayRepository.findById(original.getRelayId());
        Instant now = Instant.now();

        WebhookEvent replayed = new WebhookEvent();
        replayed.setRelayId(original.getRelayId());
        replayed.setPayload(original.getPayload());
        replayed.setHeaders(original.getHeaders() != null
                ? new LinkedHashMap<>(original.getHeaders())
                : new LinkedHashMap<>());
        replayed.setStatus(EventStatus.PENDING);
        replayed.setAttemptCount(0);
        replayed.setReceivedAt(now);
        replayed.setNextAttemptAt(now);
        replayed.setReplayOfEventId(original.getId());

        if (relayOpt.isPresent()) {
            Relay relay = relayOpt.get();
            replayed.setDestinationUrl(relay.getDestinationUrl());
            replayed.setMaxAttempts(relay.getMaxAttempts());
            replayed.setInitialRetryDelay(relay.getInitialRetryDelay());
            replayed.setMaxRetryDelay(relay.getMaxRetryDelay());
            replayed.setRetentionDuration(relay.getRetentionDuration());
            replayed.setExpiresAt(now.plusSeconds(relay.getRetentionDuration()));
        } else {
            replayed.setDestinationUrl(original.getDestinationUrl());
            replayed.setMaxAttempts(original.getMaxAttempts());
            replayed.setInitialRetryDelay(original.getInitialRetryDelay());
            replayed.setMaxRetryDelay(original.getMaxRetryDelay());
            replayed.setRetentionDuration(original.getRetentionDuration());
            replayed.setExpiresAt(now.plusSeconds(original.getRetentionDuration()));
        }

        WebhookEvent saved = eventRepository.save(replayed);
        return eventService.toSummaryResponse(saved);
    }

    @Transactional
    public void deleteDeadLetterEvent(UUID deadLetterEventId) {
        WebhookEvent event = eventService.findEventEntity(deadLetterEventId);
        if (event.getStatus() != EventStatus.DEAD_LETTER) {
            throw new BadRequestException("Only DEAD_LETTER events can be deleted from the DLQ");
        }
        eventRepository.delete(event);
    }
}
