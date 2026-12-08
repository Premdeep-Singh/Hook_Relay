package com.hookrelay.dto.response;

import com.hookrelay.model.EventStatus;

import java.time.Instant;
import java.util.UUID;

public record WebhookAcceptedResponse(
        UUID eventId,
        UUID relayId,
        EventStatus status,
        Instant receivedAt
) {
}
