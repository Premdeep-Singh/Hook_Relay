package com.hookrelay.integration;

import com.hookrelay.dto.request.UpdateRelayRequest;
import com.hookrelay.dto.response.DeliveryAttemptResponse;
import com.hookrelay.dto.response.EventDetailResponse;
import com.hookrelay.dto.response.EventSummaryResponse;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.security.WebhookAuthenticator;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryAndRetryIntegrationTest extends AbstractIntegrationTest {

    @Test
    void deliversEventWithStableEventIdAndAttemptHistory() throws Exception {
        RelayResponse relay = createRelay("delivery-ok", mockDestination.url("/receive"), 5, 150L);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(WebhookAuthenticator.SECRET_HEADER, relay.secret());
        headers.set("X-Trace-Id", "trace-99");
        String body = "{\"hello\":\"world\"}";

        WebhookAcceptedResponse accepted = restTemplate.postForObject(
                relay.ingestionPath(),
                new HttpEntity<>(body, headers),
                WebhookAcceptedResponse.class
        );
        assertThat(accepted).isNotNull();

        WebhookEvent delivered = awaitEventStatus(accepted.eventId(), EventStatus.DELIVERED, Duration.ofSeconds(10));
        assertThat(delivered.getAttemptCount()).isEqualTo(1);
        assertThat(delivered.getDeliveredAt()).isNotNull();

        assertThat(mockDestination.getDeliveries()).hasSize(1);
        RecordedDelivery received = mockDestination.getDeliveries().get(0);
        assertThat(received.body()).isEqualTo(body);
        assertThat(received.headers().get("X-Hook-Relay-Event-Id")).containsExactly(accepted.eventId().toString());
        assertThat(received.headers().get("X-Trace-Id")).containsExactly("trace-99");
        assertThat(received.headers()).doesNotContainKey("X-Hook-Secret");

        ResponseEntity<EventDetailResponse> detailResp = restTemplate.exchange(
                "/api/events/" + accepted.eventId(),
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders()),
                EventDetailResponse.class
        );
        assertThat(detailResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detailResp.getBody().payloadPreview()).isEqualTo(body);

        ResponseEntity<List<DeliveryAttemptResponse>> attemptsResp = restTemplate.exchange(
                "/api/events/" + accepted.eventId() + "/attempts",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders()),
                new ParameterizedTypeReference<>() {}
        );
        assertThat(attemptsResp.getBody()).hasSize(1);
        assertThat(attemptsResp.getBody().get(0).successful()).isTrue();
        assertThat(attemptsResp.getBody().get(0).responseStatusCode()).isEqualTo(200);
    }

    @Test
    void retriesTransientFailureWithBackoffAndReplaysFromDlq() throws Exception {
        mockDestination.enqueueStatuses(503, 503, 200);
        RelayResponse relay = createRelay("transient-relay", mockDestination.url("/retry"), 4, 150L);

        HttpHeaders headers = new HttpHeaders();
        headers.set(WebhookAuthenticator.SECRET_HEADER, relay.secret());
        WebhookAcceptedResponse accepted = restTemplate.postForObject(
                relay.ingestionPath(),
                new HttpEntity<>("{\"attempt\":1}", headers),
                WebhookAcceptedResponse.class
        );

        WebhookEvent delivered = awaitEventStatus(accepted.eventId(), EventStatus.DELIVERED, Duration.ofSeconds(15));
        assertThat(delivered.getAttemptCount()).isEqualTo(3);

        // Permanent 400 -> immediate DLQ without retries
        mockDestination.enqueueStatuses(400);
        WebhookAcceptedResponse permFail = restTemplate.postForObject(
                relay.ingestionPath(),
                new HttpEntity<>("{\"bad\":true}", headers),
                WebhookAcceptedResponse.class
        );
        WebhookEvent dlqEvent = awaitEventStatus(permFail.eventId(), EventStatus.DEAD_LETTER, Duration.ofSeconds(10));
        assertThat(dlqEvent.getAttemptCount()).isEqualTo(1);

        // Manual replay succeeds with new event referencing original
        mockDestination.setHandler(req -> 200);
        ResponseEntity<EventSummaryResponse> replayResp = restTemplate.exchange(
                "/api/dlq/" + dlqEvent.getId() + "/replay",
                HttpMethod.POST,
                new HttpEntity<>(adminHeaders()),
                EventSummaryResponse.class
        );
        assertThat(replayResp.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        UUID replayedId = replayResp.getBody().id();
        assertThat(replayResp.getBody().replayOfEventId()).isEqualTo(dlqEvent.getId());

        WebhookEvent replayedDelivered = awaitEventStatus(replayedId, EventStatus.DELIVERED, Duration.ofSeconds(10));
        assertThat(replayedDelivered.getAttemptCount()).isEqualTo(1);

        // Delete original DLQ event
        ResponseEntity<Void> delResp = restTemplate.exchange(
                "/api/dlq/" + dlqEvent.getId(),
                HttpMethod.DELETE,
                new HttpEntity<>(adminHeaders()),
                Void.class
        );
        assertThat(delResp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(eventRepository.findById(dlqEvent.getId())).isEmpty();
    }

    @Test
    void movesExhaustedExpiredAndRedirectEventsToDlqAndPreservesSnapshot() throws Exception {
        // 302 redirect disabled -> permanent failure -> DLQ
        mockDestination.setRedirectLocation("https://example.org/other");
        mockDestination.enqueueStatuses(302);
        RelayResponse relay = createRelay("dlq-cases", mockDestination.url("/old"), 2, 150L);

        HttpHeaders headers = new HttpHeaders();
        headers.set(WebhookAuthenticator.SECRET_HEADER, relay.secret());
        WebhookAcceptedResponse redirectAccepted = restTemplate.postForObject(
                relay.ingestionPath(),
                new HttpEntity<>("{\"redirect\":true}", headers),
                WebhookAcceptedResponse.class
        );
        WebhookEvent redirectDlq = awaitEventStatus(redirectAccepted.eventId(), EventStatus.DEAD_LETTER, Duration.ofSeconds(10));
        assertThat(redirectDlq.getAttemptCount()).isEqualTo(1);

        // Exhausted retries (always 500) -> DLQ after maxAttempts=2
        mockDestination.setHandler(req -> 500);
        WebhookAcceptedResponse exhaustedAccepted = restTemplate.postForObject(
                relay.ingestionPath(),
                new HttpEntity<>("{\"exhaust\":true}", headers),
                WebhookAcceptedResponse.class
        );
        WebhookEvent exhaustedDlq = awaitEventStatus(exhaustedAccepted.eventId(), EventStatus.DEAD_LETTER, Duration.ofSeconds(10));
        assertThat(exhaustedDlq.getAttemptCount()).isEqualTo(2);

        // Snapshotting: queue event to /old, update relay to /new, verify delivery still hits /old
        mockDestination.setHandler(req -> 200);
        mockDestination.getDeliveries().clear();
        WebhookEvent snapEvent = new WebhookEvent();
        snapEvent.setRelayId(relay.id());
        snapEvent.setDestinationUrl(mockDestination.url("/old"));
        snapEvent.setPayload("{}".getBytes(StandardCharsets.UTF_8));
        snapEvent.setHeaders(Map.of("Content-Type", "application/json"));
        snapEvent.setStatus(EventStatus.PENDING);
        snapEvent.setAttemptCount(0);
        snapEvent.setMaxAttempts(2);
        snapEvent.setInitialRetryDelay(150L);
        snapEvent.setMaxRetryDelay(1000L);
        snapEvent.setRetentionDuration(3600L);
        snapEvent.setReceivedAt(Instant.now());
        snapEvent.setNextAttemptAt(Instant.now().plusSeconds(1));
        snapEvent.setExpiresAt(Instant.now().plusSeconds(3600));
        snapEvent = eventRepository.save(snapEvent);

        UpdateRelayRequest updateReq = new UpdateRelayRequest();
        updateReq.setName("dlq-cases");
        updateReq.setDestinationUrl(mockDestination.url("/new"));
        restTemplate.exchange(
                "/api/relays/" + relay.id(),
                HttpMethod.PUT,
                new HttpEntity<>(updateReq, adminHeaders()),
                RelayResponse.class
        );

        awaitEventStatus(snapEvent.getId(), EventStatus.DELIVERED, Duration.ofSeconds(10));
        assertThat(mockDestination.getDeliveries())
                .anySatisfy(d -> assertThat(d.path()).isEqualTo("/old"));

        // Expired queued event -> DLQ via recovery sweep
        WebhookEvent expiredEvent = new WebhookEvent();
        expiredEvent.setRelayId(relay.id());
        expiredEvent.setDestinationUrl(mockDestination.url("/old"));
        expiredEvent.setPayload("{}".getBytes(StandardCharsets.UTF_8));
        expiredEvent.setHeaders(Map.of());
        expiredEvent.setStatus(EventStatus.PENDING);
        expiredEvent.setAttemptCount(0);
        expiredEvent.setMaxAttempts(5);
        expiredEvent.setInitialRetryDelay(150L);
        expiredEvent.setMaxRetryDelay(1000L);
        expiredEvent.setRetentionDuration(60L);
        expiredEvent.setReceivedAt(Instant.now().minusSeconds(120));
        expiredEvent.setNextAttemptAt(Instant.now().minusSeconds(10));
        expiredEvent.setExpiresAt(Instant.now().minusSeconds(5));
        expiredEvent = eventRepository.save(expiredEvent);

        WebhookEvent expiredDlq = awaitEventStatus(expiredEvent.getId(), EventStatus.DEAD_LETTER, Duration.ofSeconds(10));
        assertThat(expiredDlq.getFailureReason()).containsIgnoringCase("retention");
    }

    private WebhookEvent awaitEventStatus(UUID eventId, EventStatus target, Duration timeout) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            WebhookEvent found = eventRepository.findById(eventId).orElseThrow();
            if (found.getStatus() == target) {
                return found;
            }
            Thread.sleep(75);
        }
        WebhookEvent latest = eventRepository.findById(eventId).orElseThrow();
        assertThat(latest.getStatus()).isEqualTo(target);
        return latest;
    }
}
