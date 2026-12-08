package com.hookrelay.integration;

import com.hookrelay.dto.request.CreateRelayRequest;
import com.hookrelay.dto.request.RelayStatusUpdateRequest;
import com.hookrelay.dto.request.UpdateRelayRequest;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.dto.response.StatsResponse;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.security.HookRelayDnsResolverProvider;
import com.hookrelay.security.WebhookAuthenticator;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RelayAndIngestionIntegrationTest extends AbstractIntegrationTest {

    @Test
    void rejectsUnauthorizedManagementRequests() {
        ResponseEntity<String> relaysResp = restTemplate.getForEntity("/api/relays", String.class);
        ResponseEntity<String> eventsResp = restTemplate.getForEntity("/api/events", String.class);
        ResponseEntity<String> dlqResp = restTemplate.getForEntity("/api/dlq", String.class);
        ResponseEntity<String> statsResp = restTemplate.getForEntity("/api/stats", String.class);

        assertThat(relaysResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(eventsResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(dlqResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(statsResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void managesRelayLifecycleAndIngestsValidWebhooks() {
        RelayResponse created = createRelay("orders-relay", mockDestination.url("/webhook"), 5, 200L);
        assertThat(created.id()).isNotNull();
        assertThat(created.secret()).startsWith("hr_sec_");
        assertThat(created.ingestionPath()).isEqualTo("/hook/" + created.id());

        HttpHeaders hookHeaders = new HttpHeaders();
        hookHeaders.setContentType(MediaType.APPLICATION_JSON);
        hookHeaders.set(WebhookAuthenticator.SECRET_HEADER, created.secret());
        hookHeaders.set("X-Custom-Source", "stripe");
        String payload = "{\"orderId\":42}";

        ResponseEntity<WebhookAcceptedResponse> accepted = restTemplate.postForEntity(
                created.ingestionPath(),
                new HttpEntity<>(payload, hookHeaders),
                WebhookAcceptedResponse.class
        );

        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(accepted.getBody()).isNotNull();
        assertThat(accepted.getBody().status()).isEqualTo(EventStatus.PENDING);

        WebhookEvent persisted = eventRepository.findById(accepted.getBody().eventId()).orElseThrow();
        assertThat(new String(persisted.getPayload(), StandardCharsets.UTF_8)).isEqualTo(payload);
        assertThat(persisted.getHeaders()).containsEntry("X-Custom-Source", "stripe");
        assertThat(persisted.getHeaders()).doesNotContainKey(WebhookAuthenticator.SECRET_HEADER);

        // Disable relay and confirm 403 Forbidden
        RelayStatusUpdateRequest statusReq = new RelayStatusUpdateRequest();
        statusReq.setEnabled(false);
        ResponseEntity<RelayResponse> toggled = restTemplate.exchange(
                "/api/relays/" + created.id() + "/status",
                HttpMethod.PATCH,
                new HttpEntity<>(statusReq, adminHeaders()),
                RelayResponse.class
        );
        assertThat(toggled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(toggled.getBody().enabled()).isFalse();

        ResponseEntity<String> disabledIngest = restTemplate.postForEntity(
                created.ingestionPath(),
                new HttpEntity<>(payload, hookHeaders),
                String.class
        );
        assertThat(disabledIngest.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Update relay
        UpdateRelayRequest updateReq = new UpdateRelayRequest();
        updateReq.setName("orders-relay-updated");
        updateReq.setDestinationUrl(mockDestination.url("/webhook-v2"));
        updateReq.setEnabled(true);
        updateReq.setMaxAttempts(3);
        updateReq.setInitialRetryDelay(300L);
        updateReq.setMaxRetryDelay(3000L);
        updateReq.setRetentionDuration(7200L);

        ResponseEntity<RelayResponse> updated = restTemplate.exchange(
                "/api/relays/" + created.id(),
                HttpMethod.PUT,
                new HttpEntity<>(updateReq, adminHeaders()),
                RelayResponse.class
        );
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().name()).isEqualTo("orders-relay-updated");

        ResponseEntity<StatsResponse> stats = restTemplate.exchange(
                "/api/stats",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders()),
                StatsResponse.class
        );
        assertThat(stats.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stats.getBody().totalRelays()).isEqualTo(1L);

        ResponseEntity<Void> deleted = restTemplate.exchange(
                "/api/relays/" + created.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(adminHeaders()),
                Void.class
        );
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void enforcesAuthSsrfPayloadSizeAndRateLimits() {
        RelayResponse relay = createRelay("sec-relay", mockDestination.url("/sec"), 5, 200L);

        // Invalid secret -> 401
        HttpHeaders badHeaders = new HttpHeaders();
        badHeaders.set(WebhookAuthenticator.SECRET_HEADER, "invalid-secret");
        ResponseEntity<String> unauth = restTemplate.postForEntity(
                relay.ingestionPath(),
                new HttpEntity<>("{}", badHeaders),
                String.class
        );
        assertThat(unauth.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Oversized payload -> 413
        HttpHeaders okHeaders = new HttpHeaders();
        okHeaders.set(WebhookAuthenticator.SECRET_HEADER, relay.secret());
        String oversized = "x".repeat(70_000);
        ResponseEntity<String> tooLarge = restTemplate.postForEntity(
                relay.ingestionPath(),
                new HttpEntity<>(oversized, okHeaders),
                String.class
        );
        assertThat(tooLarge.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);

        // SSRF check when private destinations disabled -> 400
        properties.getSecurity().setAllowPrivateDestinations(false);
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(false);
        CreateRelayRequest ssrfReq = new CreateRelayRequest();
        ssrfReq.setName("ssrf-relay-" + UUID.randomUUID());
        ssrfReq.setDestinationUrl("http://127.0.0.1:8080/internal");
        ResponseEntity<String> ssrfResp = restTemplate.exchange(
                "/api/relays",
                HttpMethod.POST,
                new HttpEntity<>(ssrfReq, adminHeaders()),
                String.class
        );
        assertThat(ssrfResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Rate limit enforcement -> 429
        properties.getSecurity().setAllowPrivateDestinations(true);
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(true);
        int origRate = properties.getSecurity().getRateLimitRequestsPerSecond();
        int origBurst = properties.getSecurity().getRateLimitBurst();
        try {
            properties.getSecurity().setRateLimitRequestsPerSecond(1);
            properties.getSecurity().setRateLimitBurst(2);
            RelayResponse rateRelay = createRelay("rate-relay-" + UUID.randomUUID(), mockDestination.url("/rate"), 3, 200L);
            HttpHeaders rateHeaders = new HttpHeaders();
            rateHeaders.set(WebhookAuthenticator.SECRET_HEADER, rateRelay.secret());

            ResponseEntity<String> r1 = restTemplate.postForEntity(rateRelay.ingestionPath(), new HttpEntity<>("{}", rateHeaders), String.class);
            ResponseEntity<String> r2 = restTemplate.postForEntity(rateRelay.ingestionPath(), new HttpEntity<>("{}", rateHeaders), String.class);
            ResponseEntity<String> r3 = restTemplate.postForEntity(rateRelay.ingestionPath(), new HttpEntity<>("{}", rateHeaders), String.class);

            assertThat(r1.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            assertThat(r2.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            assertThat(r3.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        } finally {
            properties.getSecurity().setRateLimitRequestsPerSecond(origRate);
            properties.getSecurity().setRateLimitBurst(origBurst);
        }
    }
}
