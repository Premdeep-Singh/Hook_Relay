package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.policy.DeliveryResultClassifier;
import com.hookrelay.security.DestinationValidator;
import com.hookrelay.util.HeaderFilter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final HttpClient httpClient;
    private final DestinationValidator destinationValidator;
    private final HeaderFilter headerFilter;
    private final DeliveryResultClassifier classifier;
    private final RetryService retryService;
    private final HookRelayProperties properties;
    private final Timer deliveryTimer;

    public DeliveryService(
            HttpClient deliveryHttpClient,
            DestinationValidator destinationValidator,
            HeaderFilter headerFilter,
            DeliveryResultClassifier classifier,
            RetryService retryService,
            HookRelayProperties properties,
            MeterRegistry meterRegistry
    ) {
        this.httpClient = deliveryHttpClient;
        this.destinationValidator = destinationValidator;
        this.headerFilter = headerFilter;
        this.classifier = classifier;
        this.retryService = retryService;
        this.properties = properties;
        this.deliveryTimer = Timer.builder("hookrelay.delivery.duration")
                .description("Duration of outbound webhook HTTP requests")
                .register(meterRegistry);
    }

    /**
     * Executes an outbound HTTP delivery outside any database transaction.
     */
    public void deliver(WebhookEvent event, String claimToken) {
        int attemptNumber = event.getAttemptCount() + 1;
        Instant attemptedAt = Instant.now();

        DestinationValidator.DeliveryValidationResult validation =
                destinationValidator.validateForDelivery(event.getDestinationUrl());
        if (!validation.valid()) {
            Instant completedAt = Instant.now();
            long durationMs = Duration.between(attemptedAt, completedAt).toMillis();
            boolean retryable = !validation.prohibited();
            retryService.recordFailure(
                    event,
                    claimToken,
                    attemptNumber,
                    attemptedAt,
                    completedAt,
                    null,
                    durationMs,
                    retryable,
                    Optional.empty(),
                    validation.reason()
            );
            return;
        }

        Map<String, String> outboundHeaders = headerFilter.buildOutboundHeaders(
                event.getHeaders(),
                event.getId(),
                event.getRelayId(),
                event.getReplayOfEventId(),
                attemptNumber
        );

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder(validation.uri())
                .timeout(Duration.ofMillis(properties.getHttp().getRequestTimeoutMs()))
                .POST(HttpRequest.BodyPublishers.ofByteArray(
                        event.getPayload() != null ? event.getPayload() : new byte[0]));

        for (Map.Entry<String, String> header : outboundHeaders.entrySet()) {
            try {
                requestBuilder.header(header.getKey(), header.getValue());
            } catch (IllegalArgumentException ex) {
                log.debug("Skipping restricted or invalid header '{}' for event {}", header.getKey(), event.getId());
            }
        }

        HttpRequest httpRequest = requestBuilder.build();
        long startNanos = System.nanoTime();
        try {
            HttpResponse<Void> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.discarding());
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            deliveryTimer.record(Duration.ofMillis(durationMs));
            Instant completedAt = Instant.now();
            int statusCode = response.statusCode();

            DeliveryResultClassifier.Outcome outcome = classifier.classifyHttpStatus(statusCode);
            switch (outcome) {
                case SUCCESS -> retryService.recordSuccess(
                        event.getId(), claimToken, attemptNumber, attemptedAt, completedAt, statusCode, durationMs);
                case RETRYABLE_FAILURE -> {
                    Optional<Long> retryAfterMs = classifier.parseRetryAfterMillis(response.headers());
                    retryService.recordFailure(
                            event,
                            claimToken,
                            attemptNumber,
                            attemptedAt,
                            completedAt,
                            statusCode,
                            durationMs,
                            true,
                            retryAfterMs,
                            "Destination returned HTTP " + statusCode
                    );
                }
                case PERMANENT_FAILURE -> retryService.recordFailure(
                        event,
                        claimToken,
                        attemptNumber,
                        attemptedAt,
                        completedAt,
                        statusCode,
                        durationMs,
                        false,
                        Optional.empty(),
                        "Destination returned non-retryable HTTP " + statusCode
                );
            }
        } catch (HttpTimeoutException ex) {
            recordTransportFailure(event, claimToken, attemptNumber, attemptedAt, startNanos,
                    "Request timed out: " + ex.getMessage());
        } catch (IOException ex) {
            recordTransportFailure(event, claimToken, attemptNumber, attemptedAt, startNanos,
                    "Connection error: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            recordTransportFailure(event, claimToken, attemptNumber, attemptedAt, startNanos,
                    "Delivery interrupted during shutdown");
        }
    }

    private void recordTransportFailure(
            WebhookEvent event,
            String claimToken,
            int attemptNumber,
            Instant attemptedAt,
            long startNanos,
            String message
    ) {
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        deliveryTimer.record(Duration.ofMillis(durationMs));
        Instant completedAt = Instant.now();
        retryService.recordFailure(
                event,
                claimToken,
                attemptNumber,
                attemptedAt,
                completedAt,
                null,
                durationMs,
                true,
                Optional.empty(),
                message
        );
    }
}
