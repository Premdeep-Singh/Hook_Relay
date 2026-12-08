package com.hookrelay.unit;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.security.IngestionRateLimiter;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class IngestionRateLimiterTest {

    @Test
    void enforcesBurstAndIsolatesPerRelayBuckets() {
        HookRelayProperties properties = new HookRelayProperties();
        properties.getSecurity().setRateLimitRequestsPerSecond(1);
        properties.getSecurity().setRateLimitBurst(2);

        IngestionRateLimiter limiter = new IngestionRateLimiter(properties);
        UUID relayA = UUID.randomUUID();
        UUID relayB = UUID.randomUUID();

        assertThat(limiter.tryConsume(relayA)).isTrue();
        assertThat(limiter.tryConsume(relayA)).isTrue();
        assertThat(limiter.tryConsume(relayA)).isFalse();

        // Relay B maintains an independent bucket
        assertThat(limiter.tryConsume(relayB)).isTrue();
        assertThat(limiter.tryConsume(relayB)).isTrue();
        assertThat(limiter.tryConsume(relayB)).isFalse();
    }
}
