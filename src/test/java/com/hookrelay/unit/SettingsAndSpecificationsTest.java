package com.hookrelay.unit;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.request.UpdateAppSettingsRequest;
import com.hookrelay.dto.response.AppSettingsResponse;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.model.AppSettings;
import com.hookrelay.model.DeliveryAttempt;
import com.hookrelay.model.WebhookEvent;
import com.hookrelay.repository.AppSettingsRepository;
import com.hookrelay.repository.DeliveryAttemptRepository;
import com.hookrelay.repository.EventRepository;
import com.hookrelay.service.EventService;
import com.hookrelay.service.SettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SettingsAndSpecificationsTest {

    private AppSettingsRepository settingsRepository;
    private SettingsService settingsService;
    private EventRepository eventRepository;
    private DeliveryAttemptRepository attemptRepository;
    private EventService eventService;

    @BeforeEach
    void setUp() {
        settingsRepository = mock(AppSettingsRepository.class);
        HookRelayProperties properties = new HookRelayProperties();
        settingsService = new SettingsService(settingsRepository, properties);

        eventRepository = mock(EventRepository.class);
        attemptRepository = mock(DeliveryAttemptRepository.class);
        eventService = new EventService(eventRepository, attemptRepository);
    }

    @Test
    void initializesAndUpdatesAppSettingsWithValidation() {
        when(settingsRepository.findById(AppSettings.SINGLETON_ID)).thenReturn(Optional.empty());
        when(settingsRepository.save(any(AppSettings.class))).thenAnswer(inv -> inv.getArgument(0));

        AppSettingsResponse defaults = settingsService.getSettings();
        assertThat(defaults.inputPort()).isEqualTo(8080);
        assertThat(defaults.demoTargetPort()).isEqualTo(8080);
        assertThat(defaults.defaultMaxAttempts()).isEqualTo(5);

        UpdateAppSettingsRequest validReq = new UpdateAppSettingsRequest();
        validReq.setInputPort(8090);
        validReq.setDemoTargetPort(8091);
        validReq.setDefaultMaxAttempts(7);
        validReq.setDefaultInitialRetryDelayMs(2000L);
        validReq.setDefaultMaxRetryDelayMs(60000L);
        validReq.setDefaultRetentionSeconds(7200L);

        AppSettingsResponse updated = settingsService.updateSettings(validReq);
        assertThat(updated.inputPort()).isEqualTo(8090);
        assertThat(updated.demoTargetPort()).isEqualTo(8091);
        assertThat(updated.defaultMaxAttempts()).isEqualTo(7);

        UpdateAppSettingsRequest badReq = new UpdateAppSettingsRequest();
        badReq.setInputPort(8080);
        badReq.setDemoTargetPort(8080);
        badReq.setDefaultMaxAttempts(5);
        badReq.setDefaultInitialRetryDelayMs(10000L);
        badReq.setDefaultMaxRetryDelayMs(1000L);
        badReq.setDefaultRetentionSeconds(86400L);

        assertThatThrownBy(() -> settingsService.updateSettings(badReq))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void validatesEventAndAttemptSortAllowlistsAndRunsSearchQueries() {
        when(eventRepository.findAll(ArgumentMatchers.<Specification<WebhookEvent>>any(), any(PageRequest.class)))
                .thenReturn(Page.empty());
        when(attemptRepository.findAll(ArgumentMatchers.<Specification<DeliveryAttempt>>any(), any(PageRequest.class)))
                .thenReturn(Page.empty());

        PageRequest validEventPage = PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "attemptCount"));
        assertThat(eventService.listEvents(null, null, null, null, "timeout", validEventPage)).isEmpty();

        PageRequest validAttemptPage = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "responseDurationMs"));
        assertThat(eventService.listAttempts(null, null, false, 503, null, null, "err", validAttemptPage)).isEmpty();

        PageRequest invalidEventSort = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "payload"));
        assertThatThrownBy(() -> eventService.listEvents(null, null, null, null, null, invalidEventSort))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported sort field");

        PageRequest invalidAttemptSort = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "unknownField"));
        assertThatThrownBy(() -> eventService.listAttempts(null, null, null, null, null, null, null, invalidAttemptSort))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported sort field");
    }
}
