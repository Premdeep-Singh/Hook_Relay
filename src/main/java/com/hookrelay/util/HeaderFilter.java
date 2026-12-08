package com.hookrelay.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class HeaderFilter {

    private static final int MAX_HEADERS = 50;
    private static final int MAX_HEADER_VALUE_LENGTH = 4096;

    private static final Set<String> EXCLUDED_INGESTION_HEADERS = Set.of(
            "host",
            "connection",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "te",
            "trailers",
            "transfer-encoding",
            "upgrade",
            "content-length",
            "authorization",
            "x-hook-secret",
            "cookie",
            "set-cookie",
            "x-api-key"
    );

    private static final Set<String> RESTRICTED_OUTBOUND_HEADERS = Set.of(
            "host",
            "connection",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "te",
            "trailers",
            "transfer-encoding",
            "upgrade",
            "content-length",
            "expect",
            "authorization",
            "x-hook-secret",
            "cookie",
            "set-cookie"
    );

    public Map<String, String> extractPermittedHeaders(HttpServletRequest request) {
        Map<String, String> permitted = new LinkedHashMap<>();
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames == null) {
            return permitted;
        }
        while (headerNames.hasMoreElements() && permitted.size() < MAX_HEADERS) {
            String name = headerNames.nextElement();
            if (name == null || name.isBlank()) {
                continue;
            }
            String normalized = name.toLowerCase(Locale.ROOT).trim();
            if (EXCLUDED_INGESTION_HEADERS.contains(normalized) || normalized.startsWith("x-hook-relay-")) {
                continue;
            }
            String value = Collections.list(request.getHeaders(name)).stream()
                    .filter(v -> v != null && !v.isBlank())
                    .reduce((a, b) -> a + ", " + b)
                    .orElse(null);
            if (value != null) {
                if (value.length() > MAX_HEADER_VALUE_LENGTH) {
                    value = value.substring(0, MAX_HEADER_VALUE_LENGTH);
                }
                permitted.put(name, value);
            }
        }
        return permitted;
    }

    public Map<String, String> buildOutboundHeaders(
            Map<String, String> storedHeaders,
            UUID eventId,
            UUID relayId,
            UUID replayOfEventId,
            int attemptNumber
    ) {
        Map<String, String> outbound = new LinkedHashMap<>();
        if (storedHeaders != null) {
            for (Map.Entry<String, String> entry : storedHeaders.entrySet()) {
                String name = entry.getKey();
                String value = entry.getValue();
                if (name == null || value == null) {
                    continue;
                }
                String normalized = name.toLowerCase(Locale.ROOT).trim();
                if (RESTRICTED_OUTBOUND_HEADERS.contains(normalized) || normalized.startsWith("x-hook-relay-")) {
                    continue;
                }
                outbound.put(name, value);
            }
        }
        outbound.putIfAbsent("Content-Type", "application/json");
        outbound.put("X-Hook-Relay-Event-Id", eventId.toString());
        outbound.put("X-Hook-Relay-Id", relayId.toString());
        outbound.put("X-Hook-Relay-Delivery-Attempt", String.valueOf(attemptNumber));
        if (replayOfEventId != null) {
            outbound.put("X-Hook-Relay-Original-Event-Id", replayOfEventId.toString());
        }
        return outbound;
    }
}
