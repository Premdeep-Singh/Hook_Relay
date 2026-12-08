package com.hookrelay.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RelayResponse(
        UUID id,
        String name,
        String destinationUrl,
        boolean enabled,
        String ingestionPath,
        boolean signatureVerificationEnabled,
        String signatureHeader,
        int maxAttempts,
        long initialRetryDelay,
        long maxRetryDelay,
        long retentionDuration,
        Instant createdAt,
        Instant updatedAt,
        String secret
) {
}
