package com.hookrelay.unit;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.config.SecurityConfig;
import com.hookrelay.controller.DeadLetterController;
import com.hookrelay.controller.DemoController;
import com.hookrelay.controller.EventController;
import com.hookrelay.controller.RelayController;
import com.hookrelay.controller.SettingsController;
import com.hookrelay.controller.StatsController;
import com.hookrelay.controller.WebhookController;
import com.hookrelay.dto.response.AppSettingsResponse;
import com.hookrelay.dto.response.DeliveryAttemptResponse;
import com.hookrelay.dto.response.DemoRunResponse;
import com.hookrelay.dto.response.EventDetailResponse;
import com.hookrelay.dto.response.EventSummaryResponse;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.dto.response.StatsResponse;
import com.hookrelay.dto.response.WebhookAcceptedResponse;
import com.hookrelay.exception.GlobalExceptionHandler;
import com.hookrelay.exception.PayloadTooLargeException;
import com.hookrelay.model.EventStatus;
import com.hookrelay.model.Relay;
import com.hookrelay.service.DeadLetterService;
import com.hookrelay.service.DemoService;
import com.hookrelay.service.EventService;
import com.hookrelay.service.IngestionService;
import com.hookrelay.service.RelayService;
import com.hookrelay.service.SettingsService;
import com.hookrelay.service.StatsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        RelayController.class,
        WebhookController.class,
        EventController.class,
        DeadLetterController.class,
        StatsController.class,
        SettingsController.class,
        DemoController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HookRelayProperties properties;

    @MockitoBean
    private RelayService relayService;

    @MockitoBean
    private IngestionService ingestionService;

    @MockitoBean
    private EventService eventService;

    @MockitoBean
    private DeadLetterService deadLetterService;

    @MockitoBean
    private StatsService statsService;

    @MockitoBean
    private SettingsService settingsService;

    @MockitoBean
    private DemoService demoService;

    @Test
    void protectsManagementApisAndAllowsAuthenticatedCalls() throws Exception {
        mockMvc.perform(get("/api/relays")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/stats")).andExpect(status().isUnauthorized());

        when(statsService.getStats()).thenReturn(
                new StatsResponse(1, 1, 10, 2, 0, 1, 6, 1, 3, 8, 6, 2, 85.71, 1, 10));

        mockMvc.perform(get("/api/stats").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRelays").value(1))
                .andExpect(jsonPath("$.deliverySuccessRate").value(85.71));
    }

    @Test
    void handlesRelayCrudAndEventAndDlqEndpoints() throws Exception {
        UUID relayId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        RelayResponse relayResponse = new RelayResponse(
                relayId, "orders", "https://example.com/hook", true, "/hook/" + relayId,
                false, null, 5, 10000L, 1800000L, 86400L, Instant.now(), Instant.now(), "hr_sec_abc");

        when(relayService.createRelay(any())).thenReturn(relayResponse);
        when(relayService.getRelay(relayId)).thenReturn(relayResponse);
        when(relayService.updateRelay(eq(relayId), any())).thenReturn(relayResponse);
        when(relayService.updateRelayStatus(relayId, false)).thenReturn(relayResponse);
        when(relayService.findRelayEntity(relayId)).thenReturn(new Relay());
        when(eventService.listEvents(any(), any(), any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(eventService.listAttempts(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        when(eventService.getEvent(eventId)).thenReturn(new EventDetailResponse(
                eventId, relayId, "https://example.com/hook", EventStatus.DELIVERED, 1, 5,
                10000L, 1800000L, 86400L, Instant.now(), Instant.now(), Instant.now(),
                Instant.now(), Instant.now().plusSeconds(3600), null, null, null, null,
                Map.of("Content-Type", "application/json"), 2, "e30=", "{}"));
        when(eventService.getEventAttempts(eventId)).thenReturn(List.of(
                new DeliveryAttemptResponse(UUID.randomUUID(), eventId, 1, Instant.now(), Instant.now(), 200, 12L, true, null)));
        when(deadLetterService.listDeadLetterEvents(any(), any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(deadLetterService.replayEvent(eventId)).thenReturn(new EventSummaryResponse(
                UUID.randomUUID(), relayId, "https://example.com/hook", EventStatus.PENDING, 0, 5,
                Instant.now(), Instant.now(), null, null, Instant.now().plusSeconds(3600), null, eventId, 2));
        when(settingsService.getSettings()).thenReturn(new AppSettingsResponse(8080, 8080, 5, 10000L, 1800000L, 86400L, Instant.now()));
        when(settingsService.updateSettings(any())).thenReturn(new AppSettingsResponse(9090, 9090, 6, 5000L, 60000L, 3600L, Instant.now()));
        when(demoService.runLiveDemo(any())).thenReturn(new DemoRunResponse("abc", 9090, 9090, Instant.now(), eventId, List.of()));

        mockMvc.perform(post("/api/relays")
                        .with(httpBasic("admin", "admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"orders\",\"destinationUrl\":\"https://example.com/hook\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(relayId.toString()))
                .andExpect(jsonPath("$.secret").value("hr_sec_abc"));

        mockMvc.perform(get("/api/relays/" + relayId).with(httpBasic("admin", "admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(relayId.toString()));

        mockMvc.perform(put("/api/relays/" + relayId)
                        .with(httpBasic("admin", "admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"orders\",\"destinationUrl\":\"https://example.com/hook\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("orders"));

        mockMvc.perform(patch("/api/relays/" + relayId + "/status")
                        .with(httpBasic("admin", "admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/relays/" + relayId).with(httpBasic("admin", "admin")))
                .andExpect(status().isNoContent());
        verify(relayService).deleteRelay(relayId);

        mockMvc.perform(get("/api/events?search=timeout&sort=attemptCount,asc").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/attempts?successful=false&sort=responseDurationMs,desc").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/events/" + eventId).with(httpBasic("admin", "admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventId.toString()));

        mockMvc.perform(get("/api/events/" + eventId + "/attempts").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].attemptNumber").value(1));

        mockMvc.perform(get("/api/relays/" + relayId + "/events?search=order").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/dlq?search=400&sort=lastAttemptAt,desc").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/dlq/" + eventId + "/replay").with(httpBasic("admin", "admin")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.replayOfEventId").value(eventId.toString()));

        mockMvc.perform(delete("/api/dlq/" + eventId).with(httpBasic("admin", "admin")))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/settings").with(httpBasic("admin", "admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputPort").value(8080));

        mockMvc.perform(put("/api/settings")
                        .with(httpBasic("admin", "admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inputPort\":9090,\"demoTargetPort\":9090,\"defaultMaxAttempts\":6,\"defaultInitialRetryDelayMs\":5000,\"defaultMaxRetryDelayMs\":60000,\"defaultRetentionSeconds\":3600}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputPort").value(9090));

        mockMvc.perform(post("/api/demo/run")
                        .with(httpBasic("admin", "admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetPort\":9090}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputPort").value(9090));
    }

    @Test
    void ingestsWebhookAndReturnsAccepted() throws Exception {
        UUID relayId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        when(ingestionService.ingest(eq(relayId), any(), any()))
                .thenReturn(new WebhookAcceptedResponse(eventId, relayId, EventStatus.PENDING, Instant.now()));

        mockMvc.perform(post("/hook/" + relayId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ok\":true}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.eventId").value(eventId.toString()));
    }

    @Test
    void enforcesStreamingPayloadCapBeforeCallingIngestionService() throws Exception {
        UUID relayId = UUID.randomUUID();
        int origMax = properties.getQueue().getMaxPayloadBytes();
        try {
            properties.getQueue().setMaxPayloadBytes(1024);
            byte[] oversized = new byte[1025];
            mockMvc.perform(post("/hook/" + relayId)
                            .contentType(MediaType.APPLICATION_OCTET_STREAM)
                            .content(oversized))
                    .andExpect(status().isPayloadTooLarge());

            // Also verify unknown Content-Length (-1) streaming read loop enforces cap
            WebhookController controller = new WebhookController(ingestionService, properties);
            MockHttpServletRequest chunkedReq = new MockHttpServletRequest() {
                @Override
                public long getContentLengthLong() {
                    return -1L;
                }
            };
            chunkedReq.setContent(oversized);
            assertThatThrownBy(() -> controller.ingestWebhook(relayId, chunkedReq))
                    .isInstanceOf(PayloadTooLargeException.class);
            verifyNoInteractions(ingestionService);
        } finally {
            properties.getQueue().setMaxPayloadBytes(origMax);
        }
    }
}
