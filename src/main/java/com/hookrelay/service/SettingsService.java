package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.request.UpdateAppSettingsRequest;
import com.hookrelay.dto.response.AppSettingsResponse;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.model.AppSettings;
import com.hookrelay.repository.AppSettingsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

    private final AppSettingsRepository settingsRepository;
    private final HookRelayProperties properties;

    public SettingsService(AppSettingsRepository settingsRepository, HookRelayProperties properties) {
        this.settingsRepository = settingsRepository;
        this.properties = properties;
    }

    @Transactional
    public AppSettings getOrCreateEntity() {
        return settingsRepository.findById(AppSettings.SINGLETON_ID)
                .orElseGet(() -> {
                    AppSettings defaults = new AppSettings();
                    defaults.setId(AppSettings.SINGLETON_ID);
                    defaults.setInputPort(properties.getDemo().getLocalPort());
                    defaults.setDemoTargetPort(properties.getDemo().getLocalPort());
                    defaults.setDefaultMaxAttempts(properties.getRetry().getDefaultMaxAttempts());
                    defaults.setDefaultInitialRetryDelayMs(properties.getRetry().getDefaultInitialDelayMs());
                    defaults.setDefaultMaxRetryDelayMs(properties.getRetry().getDefaultMaxDelayMs());
                    defaults.setDefaultRetentionSeconds(properties.getRetention().getDefaultPendingSeconds());
                    return settingsRepository.save(defaults);
                });
    }

    @Transactional
    public AppSettingsResponse getSettings() {
        return toResponse(getOrCreateEntity());
    }

    @Transactional
    public AppSettingsResponse updateSettings(UpdateAppSettingsRequest request) {
        if (request.getDefaultMaxRetryDelayMs() < request.getDefaultInitialRetryDelayMs()) {
            throw new BadRequestException("defaultMaxRetryDelayMs must be >= defaultInitialRetryDelayMs");
        }
        AppSettings settings = getOrCreateEntity();
        settings.setInputPort(request.getInputPort());
        settings.setDemoTargetPort(request.getDemoTargetPort());
        settings.setDefaultMaxAttempts(request.getDefaultMaxAttempts());
        settings.setDefaultInitialRetryDelayMs(request.getDefaultInitialRetryDelayMs());
        settings.setDefaultMaxRetryDelayMs(request.getDefaultMaxRetryDelayMs());
        settings.setDefaultRetentionSeconds(request.getDefaultRetentionSeconds());
        return toResponse(settingsRepository.save(settings));
    }

    private AppSettingsResponse toResponse(AppSettings s) {
        return new AppSettingsResponse(
                s.getInputPort(),
                s.getDemoTargetPort(),
                s.getDefaultMaxAttempts(),
                s.getDefaultInitialRetryDelayMs(),
                s.getDefaultMaxRetryDelayMs(),
                s.getDefaultRetentionSeconds(),
                s.getUpdatedAt()
        );
    }
}
