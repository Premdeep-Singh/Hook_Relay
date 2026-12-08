package com.hookrelay.dto.response;

import com.hookrelay.model.EventStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record EventDetailResponse(
        UUID id,
        UUID relayId,
        String destinationUrl,
        EventStatus status,
        int attemptCount,
        int maxAttempts,
        long initialRetryDelay,
        long maxRetryDelay,
        long retentionDuration,
        Instant receivedAt,
        Instant nextAttemptAt,
        Instant lastAttemptAt,
        Instant deliveredAt,
        Instant expiresAt,
        String claimedBy,
        Instant leaseExpiresAt,
        String failureReason,
        UUID replayOfEventId,
        Map<String, String> headers,
        int payloadSizeBytes,
        String payloadBase64,
        String payloadPreview
) {
}
