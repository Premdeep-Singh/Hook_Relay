package com.hookrelay.controller;

import com.hookrelay.dto.response.DeliveryAttemptResponse;
import com.hookrelay.dto.response.EventDetailResponse;
import com.hookrelay.dto.response.EventSummaryResponse;
import com.hookrelay.model.EventStatus;
import com.hookrelay.service.EventService;
import com.hookrelay.service.RelayService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class EventController {

    private final EventService eventService;
    private final RelayService relayService;

    public EventController(EventService eventService, RelayService relayService) {
        this.eventService = eventService;
        this.relayService = relayService;
    }

    @GetMapping("/events")
    public Page<EventSummaryResponse> listEvents(
            @RequestParam(required = false) UUID relayId,
            @RequestParam(required = false) EventStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "receivedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return eventService.listEvents(relayId, status, from, to, search, pageable);
    }

    @GetMapping("/events/{id}")
    public EventDetailResponse getEvent(@PathVariable UUID id) {
        return eventService.getEvent(id);
    }

    @GetMapping("/events/{id}/attempts")
    public List<DeliveryAttemptResponse> getEventAttempts(@PathVariable UUID id) {
        return eventService.getEventAttempts(id);
    }

    @GetMapping("/attempts")
    public Page<DeliveryAttemptResponse> listAttempts(
            @RequestParam(required = false) UUID eventId,
            @RequestParam(required = false) UUID relayId,
            @RequestParam(required = false) Boolean successful,
            @RequestParam(required = false) Integer statusCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "attemptedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return eventService.listAttempts(eventId, relayId, successful, statusCode, from, to, search, pageable);
    }

    @GetMapping("/relays/{id}/events")
    public Page<EventSummaryResponse> listRelayEvents(
            @PathVariable UUID id,
            @RequestParam(required = false) EventStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "receivedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        relayService.findRelayEntity(id);
        return eventService.listEvents(id, status, from, to, search, pageable);
    }
}
