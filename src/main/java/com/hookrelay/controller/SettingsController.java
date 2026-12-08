package com.hookrelay.controller;

import com.hookrelay.dto.request.UpdateAppSettingsRequest;
import com.hookrelay.dto.response.AppSettingsResponse;
import com.hookrelay.service.SettingsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public AppSettingsResponse getSettings() {
        return settingsService.getSettings();
    }

    @PutMapping
    public AppSettingsResponse updateSettings(@Valid @RequestBody UpdateAppSettingsRequest request) {
        return settingsService.updateSettings(request);
    }
}
