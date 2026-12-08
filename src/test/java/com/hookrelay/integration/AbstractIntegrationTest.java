package com.hookrelay.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.request.CreateRelayRequest;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.repository.RelayRepository;
import com.hookrelay.security.HookRelayDnsResolverProvider;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.Function;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("hookrelay_test")
            .withUsername("hookrelay")
            .withPassword("hookrelay_secret");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("hookrelay.admin.username", () -> "admin");
        registry.add("hookrelay.admin.password", () -> "test-admin-pass");
        registry.add("hookrelay.worker.count", () -> "6");
        registry.add("hookrelay.worker.poll-interval-ms", () -> "150");
        registry.add("hookrelay.worker.recovery-interval-ms", () -> "400");
        registry.add("hookrelay.worker.lease-seconds", () -> "5");
        registry.add("hookrelay.http.connect-timeout-ms", () -> "2000");
        registry.add("hookrelay.http.request-timeout-ms", () -> "2000");
        registry.add("hookrelay.queue.max-payload-bytes", () -> "65536");
        registry.add("hookrelay.security.allow-private-destinations", () -> "true");
        registry.add("hookrelay.security.rate-limit-requests-per-second", () -> "200");
        registry.add("hookrelay.security.rate-limit-burst", () -> "400");
    }

    @LocalServerPort
    protected int serverPort;

    @Autowired
    protected TestRestTemplate restTemplate;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected RelayRepository relayRepository;

    @Autowired
    protected EventRepository eventRepository;

    @Autowired
    protected DeliveryAttemptRepository deliveryAttemptRepository;

    @Autowired
    protected HookRelayProperties properties;

    protected MockDestinationServer mockDestination;

    @BeforeEach
    void setUpBase() throws IOException {
        deliveryAttemptRepository.deleteAll();
        eventRepository.deleteAll();
        relayRepository.deleteAll();
        properties.getSecurity().setAllowPrivateDestinations(true);
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(true);
        mockDestination = new MockDestinationServer();
    }

    @AfterEach
    void tearDownBase() {
        if (mockDestination != null) {
            mockDestination.stop();
        }
        properties.getSecurity().setAllowPrivateDestinations(true);
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(true);
    }

    protected HttpHeaders adminHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBasicAuth("admin", "test-admin-pass");
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    protected RelayResponse createRelay(String name, String destinationUrl, int maxAttempts, long initialDelayMs) {
        CreateRelayRequest req = new CreateRelayRequest();
        req.setName(name);
        req.setDestinationUrl(destinationUrl);
        req.setMaxAttempts(maxAttempts);
        req.setInitialRetryDelay(initialDelayMs);
        req.setMaxRetryDelay(Math.max(initialDelayMs, 5000L));
        req.setRetentionDuration(3600L);
        ResponseEntity<RelayResponse> response = restTemplate.exchange(
                "/api/relays",
                HttpMethod.POST,
                new HttpEntity<>(req, adminHeaders()),
                RelayResponse.class);
        return response.getBody();
    }

    public record RecordedDelivery(
            String method,
            String path,
            Map<String, List<String>> headers,
            String body) {
    }

    public static class MockDestinationServer {
        private final HttpServer server;
        private final List<RecordedDelivery> deliveries = new CopyOnWriteArrayList<>();
        private final Queue<Integer> scriptedStatusCodes = new ConcurrentLinkedQueue<>();
        private volatile Function<RecordedDelivery, Integer> handler = req -> 200;
        private volatile long delayMillis = 0L;
        private volatile String redirectLocation = null;

        public MockDestinationServer() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            this.server.setExecutor(Executors.newCachedThreadPool());
            this.server.createContext("/", this::handle);
            this.server.start();
        }

        public String url(String path) {
            return "http://127.0.0.1:" + server.getAddress().getPort() + path;
        }

        public List<RecordedDelivery> getDeliveries() {
            return deliveries;
        }

        public void enqueueStatuses(Integer... statuses) {
            for (Integer status : statuses) {
                scriptedStatusCodes.add(status);
            }
        }

        public void setHandler(Function<RecordedDelivery, Integer> handler) {
            this.handler = handler;
        }

        public void setDelayMillis(long delayMillis) {
            this.delayMillis = delayMillis;
        }

        public void setRedirectLocation(String redirectLocation) {
            this.redirectLocation = redirectLocation;
        }

        private void handle(HttpExchange exchange) throws IOException {
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            String body = new String(bytes, StandardCharsets.UTF_8);
            Map<String, List<String>> headerMap = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            headerMap.putAll(exchange.getRequestHeaders());
            RecordedDelivery recorded = new RecordedDelivery(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().toString(),
                    Collections.unmodifiableMap(headerMap),
                    body);
            deliveries.add(recorded);

            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            Integer next = scriptedStatusCodes.poll();
            int status = next != null ? next : handler.apply(recorded);
            if (status >= 300 && status < 400 && redirectLocation != null) {
                Headers respHeaders = exchange.getResponseHeaders();
                respHeaders.add("Location", redirectLocation);
            }

            byte[] respBody = ("status=" + status).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, respBody.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(respBody);
            }
        }

        public void stop() {
            server.stop(0);
        }
    }
}
