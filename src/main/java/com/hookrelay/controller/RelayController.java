package com.hookrelay.controller;

import com.hookrelay.dto.request.CreateRelayRequest;
import com.hookrelay.dto.request.RelayStatusUpdateRequest;
import com.hookrelay.dto.request.UpdateRelayRequest;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.service.RelayService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/relays")
public class RelayController {

    private final RelayService relayService;

    public RelayController(RelayService relayService) {
        this.relayService = relayService;
    }

    @PostMapping
    public ResponseEntity<RelayResponse> createRelay(@Valid @RequestBody CreateRelayRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(relayService.createRelay(request));
    }

    @GetMapping
    public List<RelayResponse> listRelays() {
        return relayService.listRelays();
    }

    @GetMapping("/{id}")
    public RelayResponse getRelay(@PathVariable UUID id) {
        return relayService.getRelay(id);
    }

    @PutMapping("/{id}")
    public RelayResponse updateRelay(@PathVariable UUID id, @Valid @RequestBody UpdateRelayRequest request) {
        return relayService.updateRelay(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteRelay(@PathVariable UUID id) {
        relayService.deleteRelay(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status")
    public RelayResponse updateRelayStatus(
            @PathVariable UUID id,
            @Valid @RequestBody RelayStatusUpdateRequest request
    ) {
        return relayService.updateRelayStatus(id, Boolean.TRUE.equals(request.getEnabled()));
    }
}
