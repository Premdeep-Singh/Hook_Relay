package com.hookrelay.controller;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.exception.PayloadTooLargeException;
import com.hookrelay.service.IngestionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@RestController
@RequestMapping("/hook")
public class WebhookController {

    private static final int READ_BUFFER_SIZE = 8192;

    private final IngestionService ingestionService;
    private final HookRelayProperties properties;

    public WebhookController(IngestionService ingestionService, HookRelayProperties properties) {
        this.ingestionService = ingestionService;
        this.properties = properties;
    }

    @PostMapping("/{relayId}")
    public ResponseEntity<WebhookAcceptedResponse> ingestWebhook(
            @PathVariable UUID relayId,
            HttpServletRequest request
    ) throws IOException {
        byte[] payload = readBoundedPayload(request, properties.getQueue().getMaxPayloadBytes());
        WebhookAcceptedResponse response = ingestionService.ingest(relayId, request, payload);
        return ResponseEntity.accepted().body(response);
    }

    private byte[] readBoundedPayload(HttpServletRequest request, int maxPayloadBytes) throws IOException {
        long declaredLength = request.getContentLengthLong();
        if (declaredLength > maxPayloadBytes) {
            throw new PayloadTooLargeException(
                    "Payload exceeds maximum allowed size of " + maxPayloadBytes + " bytes");
        }

        int initialCapacity = declaredLength > 0 ? (int) Math.min(declaredLength, maxPayloadBytes) : 1024;
        ByteArrayOutputStream out = new ByteArrayOutputStream(initialCapacity);
        byte[] buffer = new byte[READ_BUFFER_SIZE];
        long totalRead = 0;

        try (InputStream in = request.getInputStream()) {
            int bytesRead;
            while ((bytesRead = in.read(buffer)) != -1) {
                totalRead += bytesRead;
                if (totalRead > maxPayloadBytes) {
                    throw new PayloadTooLargeException(
                            "Payload exceeds maximum allowed size of " + maxPayloadBytes + " bytes");
                }
                out.write(buffer, 0, bytesRead);
            }
        }
        return out.toByteArray();
    }
}
