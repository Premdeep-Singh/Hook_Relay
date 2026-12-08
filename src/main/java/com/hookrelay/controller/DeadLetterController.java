package com.hookrelay.controller;

import com.hookrelay.dto.response.EventSummaryResponse;
import com.hookrelay.service.DeadLetterService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/dlq")
public class DeadLetterController {

    private final DeadLetterService deadLetterService;

    public DeadLetterController(DeadLetterService deadLetterService) {
        this.deadLetterService = deadLetterService;
    }

    @GetMapping
    public Page<EventSummaryResponse> listDeadLetterEvents(
            @RequestParam(required = false) UUID relayId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "receivedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return deadLetterService.listDeadLetterEvents(relayId, from, to, search, pageable);
    }

    @PostMapping("/{eventId}/replay")
    public ResponseEntity<EventSummaryResponse> replayEvent(@PathVariable UUID eventId) {
        return ResponseEntity.accepted().body(deadLetterService.replayEvent(eventId));
    }

    @DeleteMapping("/{eventId}")
    public ResponseEntity<Void> deleteDeadLetterEvent(@PathVariable UUID eventId) {
        deadLetterService.deleteDeadLetterEvent(eventId);
        return ResponseEntity.noContent().build();
    }
}
