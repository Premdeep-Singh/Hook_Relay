package com.hookrelay.security;

import com.hookrelay.config.HookRelayProperties;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class IngestionRateLimiter {

    private final HookRelayProperties properties;
    private final ConcurrentHashMap<UUID, TokenBucket> buckets = new ConcurrentHashMap<>();

    public IngestionRateLimiter(HookRelayProperties properties) {
        this.properties = properties;
    }

    public boolean tryConsume(UUID relayId) {
        int ratePerSec = properties.getSecurity().getRateLimitRequestsPerSecond();
        int burst = Math.max(1, properties.getSecurity().getRateLimitBurst());
        TokenBucket bucket = buckets.computeIfAbsent(relayId, ignored -> new TokenBucket(burst));
        return bucket.tryConsume(ratePerSec, burst);
    }

    private static final class TokenBucket {
        private double tokens;
        private long lastRefillNanos;

        TokenBucket(int initialBurst) {
            this.tokens = initialBurst;
            this.lastRefillNanos = System.nanoTime();
        }

        synchronized boolean tryConsume(int ratePerSecond, int maxBurst) {
            long now = System.nanoTime();
            double elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0;
            if (elapsedSeconds > 0) {
                tokens = Math.min(maxBurst, tokens + elapsedSeconds * ratePerSecond);
                lastRefillNanos = now;
            }
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return true;
            }
            return false;
        }
    }
}
