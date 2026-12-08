package com.hookrelay.dto.response;

public record StatsResponse(
        long totalRelays,
        long activeRelays,
        long totalEvents,
        long pendingEvents,
        long processingEvents,
        long retryScheduledEvents,
        long deliveredEvents,
        long deadLetterEvents,
        long queueDepth,
        long totalAttempts,
        long successfulAttempts,
        long failedAttempts,
        double deliverySuccessRate,
        int activeWorkers,
        int workerPoolSize
) {
}
