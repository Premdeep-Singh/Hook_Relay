package com.hookrelay.dto.request;

import jakarta.validation.constraints.NotNull;

public class RelayStatusUpdateRequest {

    @NotNull(message = "enabled flag is required")
    private Boolean enabled;

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }
}
