package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.exception.PayloadTooLargeException;
import com.hookrelay.exception.QueueCapacityExceededException;
import com.hookrelay.exception.RateLimitExceededException;
import com.hookrelay.exception.RelayDisabledException;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.Relay;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.security.IngestionRateLimiter;
import com.hookrelay.security.WebhookAuthenticator;
import com.hookrelay.util.HeaderFilter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class IngestionService {

    private static final List<EventStatus> ACTIVE_QUEUE_STATUSES = List.of(
            EventStatus.PENDING,
            EventStatus.PROCESSING,
            EventStatus.RETRY_SCHEDULED
    );

    private final RelayService relayService;
    private final EventRepository eventRepository;
    private final WebhookAuthenticator webhookAuthenticator;
    private final IngestionRateLimiter rateLimiter;
    private final HeaderFilter headerFilter;
    private final HookRelayProperties properties;
    private final Counter ingestedCounter;

    public IngestionService(
            RelayService relayService,
            EventRepository eventRepository,
            WebhookAuthenticator webhookAuthenticator,
            IngestionRateLimiter rateLimiter,
            HeaderFilter headerFilter,
            HookRelayProperties properties,
            MeterRegistry meterRegistry
    ) {
        this.relayService = relayService;
        this.eventRepository = eventRepository;
        this.webhookAuthenticator = webhookAuthenticator;
        this.rateLimiter = rateLimiter;
        this.headerFilter = headerFilter;
        this.properties = properties;
        this.ingestedCounter = Counter.builder("hookrelay.events.ingested")
                .description("Total webhook events ingested and persisted")
                .register(meterRegistry);
    }

    @Transactional
    public WebhookAcceptedResponse ingest(UUID relayId, HttpServletRequest request, byte[] rawPayload) {
        byte[] payload = rawPayload != null ? rawPayload : new byte[0];
        if (payload.length > properties.getQueue().getMaxPayloadBytes()) {
            throw new PayloadTooLargeException(
                    "Payload exceeds maximum allowed size of " + properties.getQueue().getMaxPayloadBytes() + " bytes");
        }

        Relay relay = relayService.findRelayEntity(relayId);
        if (!Boolean.TRUE.equals(relay.getEnabled())) {
            throw new RelayDisabledException("Relay is disabled: " + relayId);
        }

        webhookAuthenticator.authenticate(relay, request, payload);

        if (!rateLimiter.tryConsume(relayId)) {
            throw new RateLimitExceededException("Ingestion rate limit exceeded for relay: " + relayId);
        }

        long activeDepth = eventRepository.countByStatusIn(ACTIVE_QUEUE_STATUSES);
        if (activeDepth >= properties.getQueue().getMaxSize()) {
            throw new QueueCapacityExceededException("Event queue capacity exceeded; retry later");
        }

        Map<String, String> headers = headerFilter.extractPermittedHeaders(request);
        Instant now = Instant.now();

        WebhookEvent event = new WebhookEvent();
        event.setRelayId(relay.getId());
        // Snapshot destination URL and policy at ingestion time.
        event.setDestinationUrl(relay.getDestinationUrl());
        event.setPayload(payload);
        event.setHeaders(headers);
        event.setStatus(EventStatus.PENDING);
        event.setAttemptCount(0);
        event.setMaxAttempts(relay.getMaxAttempts());
        event.setInitialRetryDelay(relay.getInitialRetryDelay());
        event.setMaxRetryDelay(relay.getMaxRetryDelay());
        event.setRetentionDuration(relay.getRetentionDuration());
        event.setReceivedAt(now);
        event.setNextAttemptAt(now);
        event.setExpiresAt(now.plusSeconds(relay.getRetentionDuration()));

        WebhookEvent saved = eventRepository.save(event);
        ingestedCounter.increment();

        return new WebhookAcceptedResponse(
                saved.getId(),
                saved.getRelayId(),
                saved.getStatus(),
                saved.getReceivedAt()
        );
    }
}
