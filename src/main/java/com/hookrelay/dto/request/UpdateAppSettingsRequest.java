package com.hookrelay.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public class UpdateAppSettingsRequest {

    @NotNull(message = "Input port is required")
    @Min(1)
    @Max(65535)
    private Integer inputPort;

    @NotNull(message = "Demo target port is required")
    @Min(1)
    @Max(65535)
    private Integer demoTargetPort;

    @NotNull(message = "Default max attempts is required")
    @Min(1)
    private Integer defaultMaxAttempts;

    @NotNull(message = "Default initial retry delay is required")
    @Min(100)
    private Long defaultInitialRetryDelayMs;

    @NotNull(message = "Default max retry delay is required")
    @Min(1000)
    private Long defaultMaxRetryDelayMs;

    @NotNull(message = "Default retention duration is required")
    @Min(60)
    private Long defaultRetentionSeconds;

    public Integer getInputPort() {
        return inputPort;
    }

    public void setInputPort(Integer inputPort) {
        this.inputPort = inputPort;
    }

    public Integer getDemoTargetPort() {
        return demoTargetPort;
    }

    public void setDemoTargetPort(Integer demoTargetPort) {
        this.demoTargetPort = demoTargetPort;
    }

    public Integer getDefaultMaxAttempts() {
        return defaultMaxAttempts;
    }

    public void setDefaultMaxAttempts(Integer defaultMaxAttempts) {
        this.defaultMaxAttempts = defaultMaxAttempts;
    }

    public Long getDefaultInitialRetryDelayMs() {
        return defaultInitialRetryDelayMs;
    }

    public void setDefaultInitialRetryDelayMs(Long defaultInitialRetryDelayMs) {
        this.defaultInitialRetryDelayMs = defaultInitialRetryDelayMs;
    }

    public Long getDefaultMaxRetryDelayMs() {
        return defaultMaxRetryDelayMs;
    }

    public void setDefaultMaxRetryDelayMs(Long defaultMaxRetryDelayMs) {
        this.defaultMaxRetryDelayMs = defaultMaxRetryDelayMs;
    }

    public Long getDefaultRetentionSeconds() {
        return defaultRetentionSeconds;
    }

    public void setDefaultRetentionSeconds(Long defaultRetentionSeconds) {
        this.defaultRetentionSeconds = defaultRetentionSeconds;
    }
}
