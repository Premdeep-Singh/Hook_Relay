package com.hookrelay.integration;

import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.model.EventStatus;
import com.hookrelay.security.WebhookAuthenticator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("benchmark")
class PerformanceBenchmarkIntegrationTest extends AbstractIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(PerformanceBenchmarkIntegrationTest.class);

    @Test
    void measuresIngestionAndDeliveryThroughputAndLatencies() throws Exception {
        RelayResponse relay = createRelay("perf-relay", mockDestination.url("/perf"), 3, 200L);
        int totalEvents = 200;
        int concurrency = 8;

        List<Long> ingestionLatenciesMs = Collections.synchronizedList(new ArrayList<>());
        ExecutorService producers = Executors.newFixedThreadPool(concurrency);

        long ingestStart = System.nanoTime();
        List<Future<ResponseEntity<WebhookAcceptedResponse>>> futures = new ArrayList<>();
        for (int i = 0; i < totalEvents; i++) {
            final int idx = i;
            futures.add(producers.submit(() -> {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set(WebhookAuthenticator.SECRET_HEADER, relay.secret());
                long t0 = System.nanoTime();
                ResponseEntity<WebhookAcceptedResponse> resp = restTemplate.postForEntity(
                        relay.ingestionPath(),
                        new HttpEntity<>("{\"seq\":" + idx + "}", headers),
                        WebhookAcceptedResponse.class
                );
                ingestionLatenciesMs.add((System.nanoTime() - t0) / 1_000_000L);
                return resp;
            }));
        }

        for (Future<ResponseEntity<WebhookAcceptedResponse>> f : futures) {
            assertThat(f.get().getStatusCode().value()).isEqualTo(202);
        }
        long ingestElapsedMs = Math.max(1L, (System.nanoTime() - ingestStart) / 1_000_000L);
        producers.shutdown();

        long peakQueueDepth = eventRepository.countByStatus(EventStatus.PENDING)
                + eventRepository.countByStatus(EventStatus.PROCESSING);

        long deadline = System.currentTimeMillis() + Duration.ofSeconds(30).toMillis();
        while (System.currentTimeMillis() < deadline) {
            if (eventRepository.countByStatus(EventStatus.DELIVERED) == totalEvents) {
                break;
            }
            Thread.sleep(50);
        }
        long deliveryElapsedMs = Math.max(1L, (System.nanoTime() - ingestStart) / 1_000_000L);

        assertThat(eventRepository.countByStatus(EventStatus.DELIVERED)).isEqualTo(totalEvents);

        Collections.sort(ingestionLatenciesMs);
        long p50IngestMs = ingestionLatenciesMs.get(ingestionLatenciesMs.size() / 2);
        long p95IngestMs = ingestionLatenciesMs.get((int) (ingestionLatenciesMs.size() * 0.95));
        double ingestRps = (totalEvents * 1000.0) / ingestElapsedMs;
        double deliveryRps = (totalEvents * 1000.0) / deliveryElapsedMs;

        log.info("BENCHMARK_RESULTS totalEvents={} ingestElapsedMs={} ingestRps={} deliveryElapsedMs={} deliveryRps={} p50IngestMs={} p95IngestMs={} peakQueueDepth={}",
                totalEvents, ingestElapsedMs, String.format("%.2f", ingestRps),
                deliveryElapsedMs, String.format("%.2f", deliveryRps),
                p50IngestMs, p95IngestMs, peakQueueDepth);
    }
}
