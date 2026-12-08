package com.hookrelay.dto.response;

import java.time.Instant;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        UUID eventId,
        int attemptNumber,
        Instant attemptedAt,
        Instant completedAt,
        Integer responseStatusCode,
        long responseDurationMs,
        boolean successful,
        String errorMessage
) {
}
