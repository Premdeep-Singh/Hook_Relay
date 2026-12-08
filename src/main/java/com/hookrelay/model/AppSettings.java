package com.hookrelay.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "app_settings")
public class AppSettings {

    public static final int SINGLETON_ID = 1;

    @Id
    private Integer id = SINGLETON_ID;

    @Column(name = "input_port", nullable = false)
    private Integer inputPort;

    @Column(name = "demo_target_port", nullable = false)
    private Integer demoTargetPort;

    @Column(name = "default_max_attempts", nullable = false)
    private Integer defaultMaxAttempts;

    @Column(name = "default_initial_retry_delay_ms", nullable = false)
    private Long defaultInitialRetryDelayMs;

    @Column(name = "default_max_retry_delay_ms", nullable = false)
    private Long defaultMaxRetryDelayMs;

    @Column(name = "default_retention_seconds", nullable = false)
    private Long defaultRetentionSeconds;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        if (id == null) {
            id = SINGLETON_ID;
        }
        updatedAt = Instant.now();
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
