package com.hookrelay.service;

import com.hookrelay.model.DeliveryAttempt;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.policy.RetryPolicy;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.EventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class RetryService {

    private static final Logger log = LoggerFactory.getLogger(RetryService.class);

    private final EventRepository eventRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final RetryPolicy retryPolicy;
    private final Counter successCounter;
    private final Counter retryCounter;
    private final Counter deadLetterCounter;

    public RetryService(
            EventRepository eventRepository,
            DeliveryAttemptRepository deliveryAttemptRepository,
            RetryPolicy retryPolicy,
            MeterRegistry meterRegistry
    ) {
        this.eventRepository = eventRepository;
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.retryPolicy = retryPolicy;
        this.successCounter = Counter.builder("hookrelay.deliveries.success")
                .description("Successful webhook deliveries")
                .register(meterRegistry);
        this.retryCounter = Counter.builder("hookrelay.deliveries.retried")
                .description("Webhook delivery attempts scheduled for retry")
                .register(meterRegistry);
        this.deadLetterCounter = Counter.builder("hookrelay.deliveries.dead_letter")
                .description("Webhook events moved to Dead Letter Queue")
                .register(meterRegistry);
    }

    @Transactional
    public void recordSuccess(
            UUID eventId,
            String claimToken,
            int attemptNumber,
            Instant attemptedAt,
            Instant completedAt,
            int statusCode,
            long durationMs
    ) {
        int updated = eventRepository.markDeliveredIfClaimed(
                eventId, claimToken, attemptNumber, attemptedAt, completedAt);
        if (updated == 0) {
            log.warn("Stale worker lease lost for event {}; skipping DELIVERED transition", eventId);
            return;
        }

        DeliveryAttempt attempt = buildAttempt(
                eventId, attemptNumber, attemptedAt, completedAt, statusCode, durationMs, true, null);
        deliveryAttemptRepository.save(attempt);
        successCounter.increment();
    }

    @Transactional
    public void recordFailure(
            WebhookEvent event,
            String claimToken,
            int attemptNumber,
            Instant attemptedAt,
            Instant completedAt,
            Integer statusCode,
            long durationMs,
            boolean retryable,
            Optional<Long> retryAfterMs,
            String errorMessage
    ) {
        String truncatedError = truncate(errorMessage, 1000);
        if (retryable) {
            RetryPolicy.RetryDecision decision = retryPolicy.evaluateRetry(event, attemptNumber, completedAt, retryAfterMs);
            if (decision.shouldRetry()) {
                int updated = eventRepository.markRetryScheduledIfClaimed(
                        event.getId(),
                        claimToken,
                        attemptNumber,
                        attemptedAt,
                        decision.nextAttemptAt(),
                        truncatedError
                );
                if (updated == 0) {
                    log.warn("Stale worker lease lost for event {}; skipping RETRY_SCHEDULED transition", event.getId());
                    return;
                }
                deliveryAttemptRepository.save(buildAttempt(
                        event.getId(), attemptNumber, attemptedAt, completedAt, statusCode, durationMs, false, truncatedError));
                retryCounter.increment();
                return;
            }
            String dlqReason = decision.deadLetterReason() + (truncatedError != null ? " (last error: " + truncatedError + ")" : "");
            int updated = eventRepository.markDeadLetterIfClaimed(
                    event.getId(), claimToken, attemptNumber, attemptedAt, truncate(dlqReason, 1000));
            if (updated == 0) {
                log.warn("Stale worker lease lost for event {}; skipping DEAD_LETTER transition", event.getId());
                return;
            }
            deliveryAttemptRepository.save(buildAttempt(
                    event.getId(), attemptNumber, attemptedAt, completedAt, statusCode, durationMs, false, truncatedError));
            deadLetterCounter.increment();
            return;
        }

        int updated = eventRepository.markDeadLetterIfClaimed(
                event.getId(), claimToken, attemptNumber, attemptedAt, truncatedError);
        if (updated == 0) {
            log.warn("Stale worker lease lost for event {}; skipping DEAD_LETTER transition", event.getId());
            return;
        }
        deliveryAttemptRepository.save(buildAttempt(
                event.getId(), attemptNumber, attemptedAt, completedAt, statusCode, durationMs, false, truncatedError));
        deadLetterCounter.increment();
    }

    private DeliveryAttempt buildAttempt(
            UUID eventId,
            int attemptNumber,
            Instant attemptedAt,
            Instant completedAt,
            Integer statusCode,
            long durationMs,
            boolean successful,
            String errorMessage
    ) {
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setEventId(eventId);
        attempt.setAttemptNumber(attemptNumber);
        attempt.setAttemptedAt(attemptedAt);
        attempt.setCompletedAt(completedAt);
        attempt.setResponseStatusCode(statusCode);
        attempt.setResponseDurationMs(Math.max(0L, durationMs));
        attempt.setSuccessful(successful);
        attempt.setErrorMessage(errorMessage);
        return attempt;
    }

    private String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
