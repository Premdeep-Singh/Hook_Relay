package com.hookrelay.controller;

import com.hookrelay.dto.request.DemoRunRequest;
import com.hookrelay.dto.response.DemoRunResponse;
import com.hookrelay.service.DemoService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private final DemoService demoService;

    public DemoController(DemoService demoService) {
        this.demoService = demoService;
    }

    @PostMapping("/run")
    public DemoRunResponse runLiveDemo(@Valid @RequestBody(required = false) DemoRunRequest request) {
        return demoService.runLiveDemo(request);
    }
}
