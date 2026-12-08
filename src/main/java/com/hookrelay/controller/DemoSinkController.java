package com.hookrelay.controller;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
@RequestMapping("/demo-sink")
@ConditionalOnProperty(name = "hookrelay.demo.enabled", havingValue = "true", matchIfMissing = true)
public class DemoSinkController {

    private final ConcurrentHashMap<String, AtomicInteger> flakyAttempts = new ConcurrentHashMap<>();

    @PostMapping("/ok")
    public ResponseEntity<Map<String, Object>> ok() {
        return ResponseEntity.ok(Map.of("received", true, "mode", "ok"));
    }

    @PostMapping("/flaky/{key}")
    public ResponseEntity<Map<String, Object>> flaky(@PathVariable String key) {
        int attempt = flakyAttempts.computeIfAbsent(key, ignored -> new AtomicInteger(0)).incrementAndGet();
        if (attempt == 1) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("received", false, "attempt", attempt, "reason", "Simulated transient 503 outage"));
        }
        return ResponseEntity.ok(Map.of("received", true, "attempt", attempt, "mode", "recovered"));
    }

    @PostMapping("/fail-until-replayed")
    public ResponseEntity<Map<String, Object>> failUntilReplayed(
            @RequestHeader(value = "X-Hook-Relay-Original-Event-Id", required = false) String originalEventId
    ) {
        if (originalEventId == null || originalEventId.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("received", false, "reason", "Simulated permanent 400 until replayed from DLQ"));
        }
        return ResponseEntity.ok(Map.of("received", true, "replayedFrom", originalEventId));
    }
}
