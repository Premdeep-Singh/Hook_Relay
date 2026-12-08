package com.hookrelay.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DemoRunResponse(
        String runTag,
        int inputPort,
        int targetPort,
        Instant executedAt,
        UUID dlqEventId,
        List<DemoStepResult> steps
) {
    public record DemoStepResult(
            String category,
            String title,
            String outcome,
            String detail,
            UUID relayId,
            UUID eventId
    ) {
    }
}
