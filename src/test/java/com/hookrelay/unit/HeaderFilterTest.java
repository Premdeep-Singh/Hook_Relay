package com.hookrelay.unit;

import com.hookrelay.util.HeaderFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class HeaderFilterTest {

    private final HeaderFilter headerFilter = new HeaderFilter();

    @Test
    void stripsSensitiveAndHopByHopHeadersOnIngestionAndSetsRelayMetadataOnOutbound() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Host", "relay.internal");
        request.addHeader("Authorization", "Bearer secret-token");
        request.addHeader("X-Hook-Secret", "relay-secret");
        request.addHeader("Cookie", "session=abc");
        request.addHeader("X-Api-Key", "api-key");
        request.addHeader("X-Hook-Relay-Event-Id", "spoofed-id");
        request.addHeader("X-Source-Event", "order.created");
        request.addHeader("Content-Type", "application/json");

        Map<String, String> extracted = headerFilter.extractPermittedHeaders(request);
        assertThat(extracted)
                .containsEntry("X-Source-Event", "order.created")
                .containsEntry("Content-Type", "application/json")
                .doesNotContainKeys("Host", "Authorization", "X-Hook-Secret", "Cookie", "X-Api-Key", "X-Hook-Relay-Event-Id");

        UUID eventId = UUID.randomUUID();
        UUID relayId = UUID.randomUUID();
        UUID originalId = UUID.randomUUID();

        Map<String, String> outbound = headerFilter.buildOutboundHeaders(extracted, eventId, relayId, originalId, 2);
        assertThat(outbound)
                .containsEntry("X-Source-Event", "order.created")
                .containsEntry("X-Hook-Relay-Event-Id", eventId.toString())
                .containsEntry("X-Hook-Relay-Id", relayId.toString())
                .containsEntry("X-Hook-Relay-Delivery-Attempt", "2")
                .containsEntry("X-Hook-Relay-Original-Event-Id", originalId.toString());
    }
}
