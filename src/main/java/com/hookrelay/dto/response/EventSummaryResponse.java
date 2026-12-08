package com.hookrelay.dto.response;

import com.hookrelay.model.EventStatus;

import java.time.Instant;
import java.util.UUID;

public record EventSummaryResponse(
        UUID id,
        UUID relayId,
        String destinationUrl,
        EventStatus status,
        int attemptCount,
        int maxAttempts,
        Instant receivedAt,
        Instant nextAttemptAt,
        Instant lastAttemptAt,
        Instant deliveredAt,
        Instant expiresAt,
        String failureReason,
        UUID replayOfEventId,
        int payloadSizeBytes
) {
}
