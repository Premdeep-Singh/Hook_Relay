package com.hookrelay.dto.response;

import java.time.Instant;

public record AppSettingsResponse(
        int inputPort,
        int demoTargetPort,
        int defaultMaxAttempts,
        long defaultInitialRetryDelayMs,
        long defaultMaxRetryDelayMs,
        long defaultRetentionSeconds,
        Instant updatedAt
) {
}
