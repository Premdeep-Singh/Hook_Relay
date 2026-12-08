package com.hookrelay.service;

import com.hookrelay.dto.response.DeliveryAttemptResponse;
import com.hookrelay.dto.response.EventDetailResponse;
import com.hookrelay.dto.response.EventSummaryResponse;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.exception.ResourceNotFoundException;
import com.hookrelay.model.DeliveryAttempt;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.repository.spec.AttemptSpecifications;
import com.hookrelay.repository.spec.EventSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class EventService {

    private static final int MAX_PREVIEW_BYTES = 8192;

    public static final Set<String> ALLOWED_EVENT_SORT_FIELDS = Set.of(
            "receivedAt",
            "lastAttemptAt",
            "nextAttemptAt",
            "deliveredAt",
            "expiresAt",
            "attemptCount",
            "status"
    );

    public static final Set<String> ALLOWED_ATTEMPT_SORT_FIELDS = Set.of(
            "attemptedAt",
            "completedAt",
            "responseDurationMs",
            "responseStatusCode",
            "attemptNumber",
            "successful"
    );

    private final EventRepository eventRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;

    public EventService(EventRepository eventRepository, DeliveryAttemptRepository deliveryAttemptRepository) {
        this.eventRepository = eventRepository;
        this.deliveryAttemptRepository = deliveryAttemptRepository;
    }

    @Transactional(readOnly = true)
    public Page<EventSummaryResponse> listEvents(
            UUID relayId,
            EventStatus status,
            Instant from,
            Instant to,
            Pageable pageable
    ) {
        return listEvents(relayId, status, from, to, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<EventSummaryResponse> listEvents(
            UUID relayId,
            EventStatus status,
            Instant from,
            Instant to,
            String search,
            Pageable pageable
    ) {
        validateSort(pageable.getSort(), ALLOWED_EVENT_SORT_FIELDS);
        return eventRepository.findAll(
                EventSpecifications.filterBy(relayId, status, from, to, search),
                pageable
        ).map(this::toSummaryResponse);
    }

    @Transactional(readOnly = true)
    public Page<DeliveryAttemptResponse> listAttempts(
            UUID eventId,
            UUID relayId,
            Boolean successful,
            Integer statusCode,
            Instant from,
            Instant to,
            String search,
            Pageable pageable
    ) {
        validateSort(pageable.getSort(), ALLOWED_ATTEMPT_SORT_FIELDS);
        return deliveryAttemptRepository.findAll(
                AttemptSpecifications.filterBy(eventId, relayId, successful, statusCode, from, to, search),
                pageable
        ).map(this::toAttemptResponse);
    }

    private void validateSort(Sort sort, Set<String> allowedFields) {
        for (Sort.Order order : sort) {
            if (!allowedFields.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort field: " + order.getProperty());
            }
        }
    }

    @Transactional(readOnly = true)
    public EventDetailResponse getEvent(UUID eventId) {
        WebhookEvent event = findEventEntity(eventId);
        return toDetailResponse(event);
    }

    @Transactional(readOnly = true)
    public List<DeliveryAttemptResponse> getEventAttempts(UUID eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new ResourceNotFoundException("Event not found: " + eventId);
        }
        return deliveryAttemptRepository.findByEventIdOrderByAttemptNumberAsc(eventId)
                .stream()
                .map(this::toAttemptResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public WebhookEvent findEventEntity(UUID eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found: " + eventId));
    }

    public EventSummaryResponse toSummaryResponse(WebhookEvent event) {
        int payloadLen = event.getPayload() != null ? event.getPayload().length : 0;
        return new EventSummaryResponse(
                event.getId(),
                event.getRelayId(),
                event.getDestinationUrl(),
                event.getStatus(),
                event.getAttemptCount(),
                event.getMaxAttempts(),
                event.getReceivedAt(),
                event.getNextAttemptAt(),
                event.getLastAttemptAt(),
                event.getDeliveredAt(),
                event.getExpiresAt(),
                event.getFailureReason(),
                event.getReplayOfEventId(),
                payloadLen
        );
    }

    public EventDetailResponse toDetailResponse(WebhookEvent event) {
        byte[] payload = event.getPayload() != null ? event.getPayload() : new byte[0];
        String base64 = Base64.getEncoder().encodeToString(payload);
        String preview = buildPayloadPreview(payload);
        return new EventDetailResponse(
                event.getId(),
                event.getRelayId(),
                event.getDestinationUrl(),
                event.getStatus(),
                event.getAttemptCount(),
                event.getMaxAttempts(),
                event.getInitialRetryDelay(),
                event.getMaxRetryDelay(),
                event.getRetentionDuration(),
                event.getReceivedAt(),
                event.getNextAttemptAt(),
                event.getLastAttemptAt(),
                event.getDeliveredAt(),
                event.getExpiresAt(),
                event.getClaimedBy(),
                event.getLeaseExpiresAt(),
                event.getFailureReason(),
                event.getReplayOfEventId(),
                event.getHeaders(),
                payload.length,
                base64,
                preview
        );
    }

    private DeliveryAttemptResponse toAttemptResponse(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.getId(),
                attempt.getEventId(),
                attempt.getAttemptNumber(),
                attempt.getAttemptedAt(),
                attempt.getCompletedAt(),
                attempt.getResponseStatusCode(),
                attempt.getResponseDurationMs(),
                Boolean.TRUE.equals(attempt.getSuccessful()),
                attempt.getErrorMessage()
        );
    }

    private String buildPayloadPreview(byte[] payload) {
        if (payload.length == 0) {
            return "";
        }
        int len = Math.min(payload.length, MAX_PREVIEW_BYTES);
        String text = new String(payload, 0, len, StandardCharsets.UTF_8);
        if (payload.length > MAX_PREVIEW_BYTES) {
            return text + "\n... [truncated]";
        }
        return text;
    }
}
