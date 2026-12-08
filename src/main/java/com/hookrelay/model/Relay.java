package com.hookrelay.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "relays")
public class Relay {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 255)
    private String name;

    @Column(name = "destination_url", nullable = false, length = 2048)
    private String destinationUrl;

    @Column(nullable = false)
    private Boolean enabled = Boolean.TRUE;

    @Column(name = "authentication_secret_hash", nullable = false, length = 255)
    private String authenticationSecretHash;

    @Column(name = "signature_header", length = 128)
    private String signatureHeader;

    @Column(name = "signature_secret", length = 512)
    private String signatureSecret;

    @Column(name = "max_attempts", nullable = false)
    private Integer maxAttempts;

    @Column(name = "initial_retry_delay", nullable = false)
    private Long initialRetryDelay;

    @Column(name = "max_retry_delay", nullable = false)
    private Long maxRetryDelay;

    @Column(name = "retention_duration", nullable = false)
    private Long retentionDuration;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (enabled == null) {
            enabled = Boolean.TRUE;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDestinationUrl() {
        return destinationUrl;
    }

    public void setDestinationUrl(String destinationUrl) {
        this.destinationUrl = destinationUrl;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public String getAuthenticationSecretHash() {
        return authenticationSecretHash;
    }

    public void setAuthenticationSecretHash(String authenticationSecretHash) {
        this.authenticationSecretHash = authenticationSecretHash;
    }

    public String getSignatureHeader() {
        return signatureHeader;
    }

    public void setSignatureHeader(String signatureHeader) {
        this.signatureHeader = signatureHeader;
    }

    public String getSignatureSecret() {
        return signatureSecret;
    }

    public void setSignatureSecret(String signatureSecret) {
        this.signatureSecret = signatureSecret;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(Integer maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public Long getInitialRetryDelay() {
        return initialRetryDelay;
    }

    public void setInitialRetryDelay(Long initialRetryDelay) {
        this.initialRetryDelay = initialRetryDelay;
    }

    public Long getMaxRetryDelay() {
        return maxRetryDelay;
    }

    public void setMaxRetryDelay(Long maxRetryDelay) {
        this.maxRetryDelay = maxRetryDelay;
    }

    public Long getRetentionDuration() {
        return retentionDuration;
    }

    public void setRetentionDuration(Long retentionDuration) {
        this.retentionDuration = retentionDuration;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
