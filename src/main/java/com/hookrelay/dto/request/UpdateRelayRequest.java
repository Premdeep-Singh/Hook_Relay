package com.hookrelay.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class UpdateRelayRequest {

    @NotBlank(message = "Relay name is required")
    @Size(max = 255)
    private String name;

    @NotBlank(message = "Destination URL is required")
    @Size(max = 2048)
    private String destinationUrl;

    private Boolean enabled;

    private Boolean rotateSecret = Boolean.FALSE;

    @Size(min = 16, max = 256, message = "Relay secret must be between 16 and 256 characters")
    private String secret;

    @Size(max = 128)
    private String signatureHeader;

    @Size(max = 512)
    private String signatureSecret;

    @Min(1)
    private Integer maxAttempts;

    @Min(100)
    private Long initialRetryDelay;

    @Min(1000)
    private Long maxRetryDelay;

    @Min(60)
    private Long retentionDuration;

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

    public Boolean getRotateSecret() {
        return rotateSecret;
    }

    public void setRotateSecret(Boolean rotateSecret) {
        this.rotateSecret = rotateSecret;
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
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
}
