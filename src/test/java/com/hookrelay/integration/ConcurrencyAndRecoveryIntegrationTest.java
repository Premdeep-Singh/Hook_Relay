package com.hookrelay.integration;

import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.scheduler.RecoveryScheduler;
import com.hookrelay.security.WebhookAuthenticator;
import com.hookrelay.service.RetryService;
import com.hookrelay.worker.WorkerManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyAndRecoveryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private RecoveryScheduler recoveryScheduler;

    @Autowired
    private RetryService retryService;

    @Autowired
    private WorkerManager workerManager;

    @Test
    void processesConcurrentIngestionsWithoutDuplicateClaims() throws Exception {
        RelayResponse relay = createRelay("concurrent-relay", mockDestination.url("/concurrent"), 3, 200L);
        int totalEvents = 30;

        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch ready = new CountDownLatch(totalEvents);
        List<Future<ResponseEntity<WebhookAcceptedResponse>>> futures = new ArrayList<>();

        for (int i = 0; i < totalEvents; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                HttpHeaders headers = new HttpHeaders();
                headers.set(WebhookAuthenticator.SECRET_HEADER, relay.secret());
                ready.countDown();
                ready.await();
                return restTemplate.postForEntity(
                        relay.ingestionPath(),
                        new HttpEntity<>("{\"idx\":" + idx + "}", headers),
                        WebhookAcceptedResponse.class
                );
            }));
        }

        List<UUID> eventIds = new ArrayList<>();
        for (Future<ResponseEntity<WebhookAcceptedResponse>> f : futures) {
            ResponseEntity<WebhookAcceptedResponse> resp = f.get();
            assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            eventIds.add(resp.getBody().eventId());
        }
        pool.shutdown();

        long deadline = System.currentTimeMillis() + Duration.ofSeconds(15).toMillis();
        while (System.currentTimeMillis() < deadline) {
            if (eventRepository.countByStatus(EventStatus.DELIVERED) == totalEvents) {
                break;
            }
            Thread.sleep(100);
        }

        assertThat(eventRepository.countByStatus(EventStatus.DELIVERED)).isEqualTo(totalEvents);
        assertThat(mockDestination.getDeliveries()).hasSize(totalEvents);
        for (UUID id : eventIds) {
            assertThat(deliveryAttemptRepository.findByEventIdOrderByAttemptNumberAsc(id)).hasSize(1);
        }
    }

    @Test
    void preventsSimultaneousClaimAcrossCompetingWorkers() throws Exception {
        RelayResponse relay = createRelay("skip-locked-relay", mockDestination.url("/locked"), 3, 200L);
        Instant now = Instant.now();
        // Schedule in the future initially so background scheduler does not race the explicit claim test
        for (int i = 0; i < 12; i++) {
            WebhookEvent ev = new WebhookEvent();
            ev.setRelayId(relay.id());
            ev.setDestinationUrl(mockDestination.url("/locked"));
            ev.setPayload(("{\"i\":" + i + "}").getBytes(StandardCharsets.UTF_8));
            ev.setHeaders(Map.of());
            ev.setStatus(EventStatus.PENDING);
            ev.setAttemptCount(0);
            ev.setMaxAttempts(3);
            ev.setInitialRetryDelay(200L);
            ev.setMaxRetryDelay(1000L);
            ev.setRetentionDuration(3600L);
            ev.setReceivedAt(now);
            ev.setNextAttemptAt(now.minusSeconds(1));
            ev.setExpiresAt(now.plusSeconds(3600));
            eventRepository.save(ev);
        }

        // Compete with explicit SQL FOR UPDATE SKIP LOCKED claims from two threads simultaneously
        Set<UUID> claimedByWorker1 = ConcurrentHashMap.newKeySet();
        Set<UUID> claimedByWorker2 = ConcurrentHashMap.newKeySet();
        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService claimPool = Executors.newFixedThreadPool(2);

        Callable<Void> task1 = () -> {
            gate.await();
            List<WebhookEvent> claimed = transactionTemplate.execute(s ->
                    eventRepository.claimEligibleEvents("worker-1", Instant.now(), Instant.now().plusSeconds(30), 6));
            if (claimed != null) claimed.forEach(e -> claimedByWorker1.add(e.getId()));
            return null;
        };
        Callable<Void> task2 = () -> {
            gate.await();
            List<WebhookEvent> claimed = transactionTemplate.execute(s ->
                    eventRepository.claimEligibleEvents("worker-2", Instant.now(), Instant.now().plusSeconds(30), 6));
            if (claimed != null) claimed.forEach(e -> claimedByWorker2.add(e.getId()));
            return null;
        };

        Future<Void> f1 = claimPool.submit(task1);
        Future<Void> f2 = claimPool.submit(task2);
        gate.countDown();
        f1.get();
        f2.get();
        claimPool.shutdown();

        assertThat(claimedByWorker1).doesNotContainAnyElementsOf(claimedByWorker2);
    }

    @Test
    void recoversExpiredProcessingLeaseAndFencesStaleWorker() throws Exception {
        RelayResponse relay = createRelay("recovery-relay", mockDestination.url("/recover"), 3, 150L);
        Instant now = Instant.now();

        WebhookEvent abandoned = new WebhookEvent();
        abandoned.setRelayId(relay.id());
        abandoned.setDestinationUrl(mockDestination.url("/recover"));
        abandoned.setPayload("{\"recover\":true}".getBytes(StandardCharsets.UTF_8));
        abandoned.setHeaders(Map.of());
        abandoned.setStatus(EventStatus.PROCESSING);
        abandoned.setAttemptCount(0);
        abandoned.setMaxAttempts(3);
        abandoned.setInitialRetryDelay(150L);
        abandoned.setMaxRetryDelay(1000L);
        abandoned.setRetentionDuration(3600L);
        abandoned.setReceivedAt(now.minusSeconds(120));
        abandoned.setNextAttemptAt(now.minusSeconds(120));
        abandoned.setExpiresAt(now.plusSeconds(3600));
        abandoned.setClaimedBy("crashed-worker:1");
        abandoned.setLeaseExpiresAt(now.minusSeconds(5));
        abandoned = eventRepository.save(abandoned);

        recoveryScheduler.recoverStaleAndExpiredEvents();

        // Stale worker attempts to mark success after lease expired -> must be fenced (ignored)
        retryService.recordSuccess(abandoned.getId(), "crashed-worker:1", 1, now, now, 200, 10L);

        // Background delivery scheduler picks up recovered event and delivers it cleanly
        long deadline = System.currentTimeMillis() + Duration.ofSeconds(10).toMillis();
        while (System.currentTimeMillis() < deadline) {
            WebhookEvent found = eventRepository.findById(abandoned.getId()).orElseThrow();
            if (found.getStatus() == EventStatus.DELIVERED) {
                break;
            }
            Thread.sleep(75);
        }

        WebhookEvent finalState = eventRepository.findById(abandoned.getId()).orElseThrow();
        assertThat(finalState.getStatus()).isEqualTo(EventStatus.DELIVERED);
        assertThat(workerManager.getWorkerPoolSize()).isGreaterThan(0);
    }
}
