package com.hookrelay.model;

public enum EventStatus {
    PENDING,
    PROCESSING,
    RETRY_SCHEDULED,
    DELIVERED,
    DEAD_LETTER
}
