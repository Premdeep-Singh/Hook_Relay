package com.hookrelay.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public class DemoRunRequest {

    @Min(1)
    @Max(65535)
    private Integer targetPort;

    public Integer getTargetPort() {
        return targetPort;
    }

    public void setTargetPort(Integer targetPort) {
        this.targetPort = targetPort;
    }
}
