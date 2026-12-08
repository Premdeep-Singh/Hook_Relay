package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.request.CreateRelayRequest;
import com.hookrelay.dto.request.DemoRunRequest;
import com.hookrelay.dto.response.DemoRunResponse;
import com.hookrelay.dto.response.DemoRunResponse.DemoStepResult;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.model.AppSettings;
import com.hookrelay.security.WebhookAuthenticator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class DemoService {

    private final RelayService relayService;
    private final SettingsService settingsService;
    private final WebhookAuthenticator webhookAuthenticator;
    private final HookRelayProperties properties;
    private final ObjectProvider<ServletWebServerApplicationContext> webServerContext;
    private final RestClient restClient = RestClient.create();

    public DemoService(
            RelayService relayService,
            SettingsService settingsService,
            WebhookAuthenticator webhookAuthenticator,
            HookRelayProperties properties,
            ObjectProvider<ServletWebServerApplicationContext> webServerContext
    ) {
        this.relayService = relayService;
        this.settingsService = settingsService;
        this.webhookAuthenticator = webhookAuthenticator;
        this.properties = properties;
        this.webServerContext = webServerContext;
    }

    public DemoRunResponse runLiveDemo(DemoRunRequest request) {
        if (!properties.getDemo().isEnabled()) {
            throw new BadRequestException("Demo mode is disabled");
        }

        AppSettings settings = settingsService.getOrCreateEntity();
        int localPort = resolveLocalPort();
        int inputPort = settings.getInputPort();
        int targetPort = (request != null && request.getTargetPort() != null)
                ? request.getTargetPort()
                : settings.getDemoTargetPort();

        String ingestionBaseUrl = "http://127.0.0.1:" + localPort;
        String targetBaseUrl = "http://127.0.0.1:" + targetPort;
        String runTag = UUID.randomUUID().toString().substring(0, 6);
        List<DemoStepResult> steps = new ArrayList<>();

        // 1. Configure relays for Success (with HMAC), Transient Retry, DLQ Replay, and Disabled Guard
        String hmacSecret = "demo-hmac-" + runTag;
        RelayResponse successRelay;
        try {
            successRelay = createDemoRelay(
                    "demo-success-" + runTag, targetBaseUrl + "/demo-sink/ok", 3, 500L, hmacSecret);
        } catch (BadRequestException ex) {
            steps.add(new DemoStepResult(
                    "Security Decision",
                    "Custom Target Port Blocked by SSRF Policy",
                    "BLOCKED (400)",
                    "Target port " + targetPort + " was rejected because HOOKRELAY_ALLOW_PRIVATE_DESTINATIONS=false and built-in demo sink listens on port "
                            + localPort + ": " + ex.getMessage(),
                    null,
                    null
            ));
            return new DemoRunResponse(runTag, inputPort, targetPort, Instant.now(), null, steps);
        }
        RelayResponse flakyRelay = createDemoRelay(
                "demo-flaky-" + runTag, targetBaseUrl + "/demo-sink/flaky/" + runTag, 4, 500L, null);
        RelayResponse dlqRelay = createDemoRelay(
                "demo-dlq-" + runTag, targetBaseUrl + "/demo-sink/fail-until-replayed", 3, 500L, null);
        RelayResponse disabledRelay = createDemoRelay(
                "demo-disabled-" + runTag, targetBaseUrl + "/demo-sink/ok", 3, 500L, null);
        relayService.updateRelayStatus(disabledRelay.id(), false);

        steps.add(new DemoStepResult(
                "Relay Management",
                "Configured 4 Demo Relays",
                "CONFIGURED",
                "Created HMAC-signed success relay, transient-503 retry relay, 400-to-DLQ replay relay, and disabled relay (inputPort="
                        + inputPort + ", targetPort=" + targetPort + ").",
                successRelay.id(),
                null
        ));

        // 2. SSRF protection check
        try {
            CreateRelayRequest ssrfReq = new CreateRelayRequest();
            ssrfReq.setName("demo-ssrf-" + runTag);
            ssrfReq.setDestinationUrl("http://169.254.169.254/latest/meta-data/");
            relayService.createRelay(ssrfReq);
            steps.add(new DemoStepResult(
                    "Security Decision", "SSRF Metadata Target Check", "WARNING",
                    "Private destinations are currently allowed; SSRF target was not blocked.", null, null));
        } catch (BadRequestException ex) {
            steps.add(new DemoStepResult(
                    "Security Decision", "SSRF Metadata Target Blocked", "BLOCKED (400)",
                    ex.getMessage(), null, null));
        }

        // 3. Invalid webhook secret check -> 401
        try {
            restClient.post()
                    .uri(ingestionBaseUrl + successRelay.ingestionPath())
                    .header(WebhookAuthenticator.SECRET_HEADER, "invalid-demo-secret")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"demo\":\"bad-auth\"}")
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Unauthorized ex) {
            steps.add(new DemoStepResult(
                    "Security Decision", "Invalid Relay Secret Rejected", "REJECTED (401)",
                    "POST /hook/{id} with an invalid X-Hook-Secret was rejected with HTTP 401 Unauthorized.",
                    successRelay.id(), null));
        }

        // 4. Disabled relay check -> 403
        try {
            restClient.post()
                    .uri(ingestionBaseUrl + disabledRelay.ingestionPath())
                    .header(WebhookAuthenticator.SECRET_HEADER, disabledRelay.secret())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"demo\":\"disabled-relay\"}")
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Forbidden ex) {
            steps.add(new DemoStepResult(
                    "Management Decision", "Disabled Relay Guard Enforced", "REJECTED (403)",
                    "Toggling a relay off immediately blocks incoming webhooks with HTTP 403 Forbidden.",
                    disabledRelay.id(), null));
        }

        // 5. Valid HMAC-signed ingestion -> 202 Accepted -> DELIVERED
        String okPayload = "{\"demo\":\"success\",\"run\":\"" + runTag + "\"}";
        String ts = String.valueOf(Instant.now().getEpochSecond());
        byte[] signedInput = (ts + "." + okPayload).getBytes(StandardCharsets.UTF_8);
        String signature = "sha256=" + webhookAuthenticator.computeHmacSha256Hex(hmacSecret, signedInput);

        WebhookAcceptedResponse okAccepted = restClient.post()
                .uri(ingestionBaseUrl + successRelay.ingestionPath())
                .header(WebhookAuthenticator.SECRET_HEADER, successRelay.secret())
                .header(WebhookAuthenticator.TIMESTAMP_HEADER, ts)
                .header(WebhookAuthenticator.DEFAULT_SIGNATURE_HEADER, signature)
                .header("X-Demo-Trace", "demo-" + runTag)
                .contentType(MediaType.APPLICATION_JSON)
                .body(okPayload)
                .retrieve()
                .body(WebhookAcceptedResponse.class);

        steps.add(new DemoStepResult(
                "Delivery Engine",
                "HMAC-Signed Webhook Accepted & Dispatched",
                "QUEUED (202)",
                "Verified secret + HMAC-SHA256 signature, persisted event, and queued delivery to /demo-sink/ok.",
                successRelay.id(),
                okAccepted != null ? okAccepted.eventId() : null
        ));

        // 6. Transient 503 failure -> RETRY_SCHEDULED -> DELIVERED
        WebhookAcceptedResponse flakyAccepted = restClient.post()
                .uri(ingestionBaseUrl + flakyRelay.ingestionPath())
                .header(WebhookAuthenticator.SECRET_HEADER, flakyRelay.secret())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"demo\":\"retry-recovery\",\"run\":\"" + runTag + "\"}")
                .retrieve()
                .body(WebhookAcceptedResponse.class);

        steps.add(new DemoStepResult(
                "Retry Engine",
                "Transient 503 Outage -> Automatic Retry",
                "QUEUED (202)",
                "Attempt 1 receives HTTP 503, triggers exponential backoff retry, and attempt 2 recovers with HTTP 200.",
                flakyRelay.id(),
                flakyAccepted != null ? flakyAccepted.eventId() : null
        ));

        // 7. Permanent 400 -> DEAD_LETTER (replayable via DLQ)
        WebhookAcceptedResponse dlqAccepted = restClient.post()
                .uri(ingestionBaseUrl + dlqRelay.ingestionPath())
                .header(WebhookAuthenticator.SECRET_HEADER, dlqRelay.secret())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"demo\":\"dlq-replay\",\"run\":\"" + runTag + "\"}")
                .retrieve()
                .body(WebhookAcceptedResponse.class);

        UUID dlqEventId = dlqAccepted != null ? dlqAccepted.eventId() : null;
        steps.add(new DemoStepResult(
                "Dead Letter Queue",
                "Permanent 400 Failure -> Moved to DLQ",
                "QUEUED (202)",
                "HTTP 400 is classified as permanent and moves straight to DEAD_LETTER; Replay sets X-Hook-Relay-Original-Event-Id and succeeds.",
                dlqRelay.id(),
                dlqEventId
        ));

        return new DemoRunResponse(runTag, inputPort, targetPort, Instant.now(), dlqEventId, steps);
    }

    private RelayResponse createDemoRelay(
            String name, String destinationUrl, int maxAttempts, long initialDelayMs, String hmacSecret) {
        CreateRelayRequest req = new CreateRelayRequest();
        req.setName(name);
        req.setDestinationUrl(destinationUrl);
        req.setEnabled(true);
        req.setMaxAttempts(maxAttempts);
        req.setInitialRetryDelay(initialDelayMs);
        req.setMaxRetryDelay(5000L);
        req.setRetentionDuration(3600L);
        if (hmacSecret != null) {
            req.setSignatureHeader(WebhookAuthenticator.DEFAULT_SIGNATURE_HEADER);
            req.setSignatureSecret(hmacSecret);
        }
        return relayService.createRelay(req);
    }

    private int resolveLocalPort() {
        ServletWebServerApplicationContext ctx = webServerContext.getIfAvailable();
        if (ctx != null && ctx.getWebServer() != null) {
            return ctx.getWebServer().getPort();
        }
        return properties.getDemo().getLocalPort();
    }
}