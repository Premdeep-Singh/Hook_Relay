package com.hookrelay.policy;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.model.WebhookEvent;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class RetryPolicy {

    private final HookRelayProperties properties;

    public RetryPolicy(HookRelayProperties properties) {
        this.properties = properties;
    }

    public RetryDecision evaluateRetry(WebhookEvent event, int completedAttemptNumber, Instant now, Optional<Long> retryAfterMillis) {
        if (completedAttemptNumber >= event.getMaxAttempts()) {
            return RetryDecision.deadLetter("Maximum delivery attempts (" + event.getMaxAttempts() + ") exhausted");
        }
        if (!now.isBefore(event.getExpiresAt())) {
            return RetryDecision.deadLetter("Event retention period exceeded");
        }

        long delayMs = computeDelayMillis(
                completedAttemptNumber,
                event.getInitialRetryDelay(),
                event.getMaxRetryDelay(),
                retryAfterMillis
        );
        Instant nextAttemptAt = now.plusMillis(delayMs);

        if (!nextAttemptAt.isBefore(event.getExpiresAt())) {
            return RetryDecision.deadLetter("Event retention period would expire before next scheduled retry");
        }

        return RetryDecision.retryAt(nextAttemptAt);
    }

    public long computeDelayMillis(
            int completedAttemptNumber,
            long initialDelayMs,
            long maxDelayMs,
            Optional<Long> retryAfterMillis
    ) {
        double multiplier = properties.getRetry().getBackoffMultiplier();
        double rawBackoff = initialDelayMs * Math.pow(multiplier, Math.max(0, completedAttemptNumber - 1));
        long cappedBackoff = (long) Math.min(rawBackoff, (double) maxDelayMs);

        double jitterFactor = properties.getRetry().getJitterFactor();
        long jittered = cappedBackoff;
        if (jitterFactor > 0.0) {
            double randomOffset = ThreadLocalRandom.current().nextDouble(-jitterFactor, jitterFactor);
            jittered = Math.round(cappedBackoff * (1.0 + randomOffset));
            jittered = Math.max(Math.min(initialDelayMs, maxDelayMs), Math.min(maxDelayMs, jittered));
        }

        if (retryAfterMillis.isPresent()) {
            long retryAfter = Math.max(0L, Math.min(maxDelayMs, retryAfterMillis.get()));
            return Math.max(jittered, retryAfter);
        }
        return jittered;
    }

    public record RetryDecision(boolean shouldRetry, Instant nextAttemptAt, String deadLetterReason) {
        public static RetryDecision retryAt(Instant nextAttemptAt) {
            return new RetryDecision(true, nextAttemptAt, null);
        }

        public static RetryDecision deadLetter(String reason) {
            return new RetryDecision(false, null, reason);
        }
    }
}
