package com.hookrelay.unit;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.policy.RetryPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    private HookRelayProperties properties;
    private RetryPolicy retryPolicy;

    @BeforeEach
    void setUp() {
        properties = new HookRelayProperties();
        properties.getRetry().setBackoffMultiplier(2.0);
        properties.getRetry().setJitterFactor(0.2);
        retryPolicy = new RetryPolicy(properties);
    }

    @Test
    void evaluateRetryMovesToDeadLetterWhenMaxAttemptsReached() {
        WebhookEvent event = baseEvent(5, 10_000L, 1_800_000L, Instant.now().plusSeconds(3600));
        RetryPolicy.RetryDecision decision = retryPolicy.evaluateRetry(event, 5, Instant.now(), Optional.empty());

        assertThat(decision.shouldRetry()).isFalse();
        assertThat(decision.deadLetterReason()).contains("Maximum delivery attempts");
    }

    @Test
    void evaluateRetryMovesToDeadLetterWhenAlreadyExpired() {
        Instant now = Instant.now();
        WebhookEvent event = baseEvent(5, 10_000L, 1_800_000L, now.minusSeconds(1));
        RetryPolicy.RetryDecision decision = retryPolicy.evaluateRetry(event, 1, now, Optional.empty());

        assertThat(decision.shouldRetry()).isFalse();
        assertThat(decision.deadLetterReason()).contains("retention period exceeded");
    }

    @Test
    void evaluateRetryMovesToDeadLetterWhenNextAttemptWouldExceedExpiration() {
        Instant now = Instant.now();
        WebhookEvent event = baseEvent(5, 30_000L, 60_000L, now.plusSeconds(10));
        RetryPolicy.RetryDecision decision = retryPolicy.evaluateRetry(event, 1, now, Optional.empty());

        assertThat(decision.shouldRetry()).isFalse();
        assertThat(decision.deadLetterReason()).contains("would expire");
    }

    @Test
    void computeDelayAppliesExponentialBackoffJitterAndMaxCap() {
        properties.getRetry().setJitterFactor(0.0);
        long attempt1 = retryPolicy.computeDelayMillis(1, 10_000L, 100_000L, Optional.empty());
        long attempt2 = retryPolicy.computeDelayMillis(2, 10_000L, 100_000L, Optional.empty());
        long attempt3 = retryPolicy.computeDelayMillis(3, 10_000L, 100_000L, Optional.empty());
        long attempt5 = retryPolicy.computeDelayMillis(5, 10_000L, 100_000L, Optional.empty());

        assertThat(attempt1).isEqualTo(10_000L);
        assertThat(attempt2).isEqualTo(20_000L);
        assertThat(attempt3).isEqualTo(40_000L);
        assertThat(attempt5).isEqualTo(100_000L);

        properties.getRetry().setJitterFactor(0.2);
        for (int i = 0; i < 50; i++) {
            long jittered = retryPolicy.computeDelayMillis(2, 10_000L, 100_000L, Optional.empty());
            assertThat(jittered).isBetween(16_000L, 24_000L);
        }
    }

    @Test
    void computeDelayRespectsRetryAfterWithinMaxDelayBounds() {
        properties.getRetry().setJitterFactor(0.0);
        long honored = retryPolicy.computeDelayMillis(1, 10_000L, 120_000L, Optional.of(45_000L));
        long clamped = retryPolicy.computeDelayMillis(1, 10_000L, 120_000L, Optional.of(500_000L));

        assertThat(honored).isEqualTo(45_000L);
        assertThat(clamped).isEqualTo(120_000L);
    }

    private WebhookEvent baseEvent(int maxAttempts, long initialDelayMs, long maxDelayMs, Instant expiresAt) {
        WebhookEvent event = new WebhookEvent();
        event.setMaxAttempts(maxAttempts);
        event.setInitialRetryDelay(initialDelayMs);
        event.setMaxRetryDelay(maxDelayMs);
        event.setExpiresAt(expiresAt);
        return event;
    }
}
