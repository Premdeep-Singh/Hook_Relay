package com.hookrelay.service;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.dto.request.CreateRelayRequest;
import com.hookrelay.dto.request.UpdateRelayRequest;
import com.hookrelay.dto.response.RelayResponse;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.exception.ResourceNotFoundException;
import com.hookrelay.model.AppSettings;
import com.hookrelay.model.Relay;
import com.hookrelay.repository.RelayRepository;
import com.hookrelay.security.DestinationValidator;
import com.hookrelay.security.WebhookAuthenticator;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class RelayService {

    private final RelayRepository relayRepository;
    private final DestinationValidator destinationValidator;
    private final WebhookAuthenticator webhookAuthenticator;
    private final SettingsService settingsService;

    public RelayService(
            RelayRepository relayRepository,
            DestinationValidator destinationValidator,
            WebhookAuthenticator webhookAuthenticator,
            SettingsService settingsService) {
        this.relayRepository = relayRepository;
        this.destinationValidator = destinationValidator;
        this.webhookAuthenticator = webhookAuthenticator;
        this.settingsService = settingsService;
    }

    @Transactional
    public RelayResponse createRelay(CreateRelayRequest request) {
        String trimmedName = request.getName().trim();
        if (relayRepository.existsByName(trimmedName)) {
            throw new BadRequestException("A relay with name '" + trimmedName + "' already exists");
        }

        destinationValidator.validateForConfiguration(request.getDestinationUrl());

        AppSettings defaults = settingsService.getOrCreateEntity();
        int maxAttempts = request.getMaxAttempts() != null
                ? request.getMaxAttempts()
                : defaults.getDefaultMaxAttempts();
        long initialDelay = request.getInitialRetryDelay() != null
                ? request.getInitialRetryDelay()
                : defaults.getDefaultInitialRetryDelayMs();
        long maxDelay = request.getMaxRetryDelay() != null
                ? request.getMaxRetryDelay()
                : defaults.getDefaultMaxRetryDelayMs();
        long retention = request.getRetentionDuration() != null
                ? request.getRetentionDuration()
                : defaults.getDefaultRetentionSeconds();

        validatePolicyBounds(initialDelay, maxDelay);

        String rawSecret = (request.getSecret() != null && !request.getSecret().isBlank())
                ? request.getSecret().trim()
                : webhookAuthenticator.generateSecret();

        Relay relay = new Relay();
        relay.setName(trimmedName);
        relay.setDestinationUrl(request.getDestinationUrl().trim());
        relay.setEnabled(request.getEnabled() != null ? request.getEnabled() : Boolean.TRUE);
        relay.setAuthenticationSecretHash(webhookAuthenticator.hashSecret(rawSecret));
        applySignatureConfig(relay, request.getSignatureHeader(), request.getSignatureSecret());
        relay.setMaxAttempts(maxAttempts);
        relay.setInitialRetryDelay(initialDelay);
        relay.setMaxRetryDelay(maxDelay);
        relay.setRetentionDuration(retention);

        Relay saved = relayRepository.save(relay);
        return toResponse(saved, rawSecret);
    }

    @Transactional(readOnly = true)
    public List<RelayResponse> listRelays() {
        return relayRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(relay -> toResponse(relay, null))
                .toList();
    }

    @Transactional(readOnly = true)
    public RelayResponse getRelay(UUID id) {
        Relay relay = findRelayEntity(id);
        return toResponse(relay, null);
    }

    @Transactional(readOnly = true)
    public Relay findRelayEntity(UUID id) {
        return relayRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Relay not found: " + id));
    }

    @Transactional
    public RelayResponse updateRelay(UUID id, UpdateRelayRequest request) {
        Relay relay = findRelayEntity(id);
        String trimmedName = request.getName().trim();
        if (relayRepository.existsByNameAndIdNot(trimmedName, id)) {
            throw new BadRequestException("A relay with name '" + trimmedName + "' already exists");
        }

        destinationValidator.validateForConfiguration(request.getDestinationUrl());

        long initialDelay = request.getInitialRetryDelay() != null
                ? request.getInitialRetryDelay()
                : relay.getInitialRetryDelay();
        long maxDelay = request.getMaxRetryDelay() != null
                ? request.getMaxRetryDelay()
                : relay.getMaxRetryDelay();
        validatePolicyBounds(initialDelay, maxDelay);

        relay.setName(trimmedName);
        relay.setDestinationUrl(request.getDestinationUrl().trim());
        if (request.getEnabled() != null) {
            relay.setEnabled(request.getEnabled());
        }
        if (request.getMaxAttempts() != null) {
            relay.setMaxAttempts(request.getMaxAttempts());
        }
        relay.setInitialRetryDelay(initialDelay);
        relay.setMaxRetryDelay(maxDelay);
        if (request.getRetentionDuration() != null) {
            relay.setRetentionDuration(request.getRetentionDuration());
        }

        if (request.getSignatureHeader() != null || request.getSignatureSecret() != null) {
            applySignatureConfig(relay, request.getSignatureHeader(), request.getSignatureSecret());
        }

        String revealedSecret = null;
        if (request.getSecret() != null && !request.getSecret().isBlank()) {
            revealedSecret = request.getSecret().trim();
            relay.setAuthenticationSecretHash(webhookAuthenticator.hashSecret(revealedSecret));
        } else if (Boolean.TRUE.equals(request.getRotateSecret())) {
            revealedSecret = webhookAuthenticator.generateSecret();
            relay.setAuthenticationSecretHash(webhookAuthenticator.hashSecret(revealedSecret));
        }

        Relay saved = relayRepository.save(relay);
        return toResponse(saved, revealedSecret);
    }

    @Transactional
    public RelayResponse updateRelayStatus(UUID id, boolean enabled) {
        Relay relay = findRelayEntity(id);
        relay.setEnabled(enabled);
        Relay saved = relayRepository.save(relay);
        return toResponse(saved, null);
    }

    @Transactional
    public void deleteRelay(UUID id) {
        Relay relay = findRelayEntity(id);
        relayRepository.delete(relay);
    }

    private void applySignatureConfig(Relay relay, String signatureHeader, String signatureSecret) {
        if (signatureSecret == null || signatureSecret.isBlank()) {
            relay.setSignatureSecret(null);
            relay.setSignatureHeader(null);
        } else {
            relay.setSignatureSecret(signatureSecret.trim());
            relay.setSignatureHeader(
                    (signatureHeader != null && !signatureHeader.isBlank())
                            ? signatureHeader.trim()
                            : WebhookAuthenticator.DEFAULT_SIGNATURE_HEADER);
        }
    }

    private void validatePolicyBounds(long initialDelay, long maxDelay) {
        if (maxDelay < initialDelay) {
            throw new BadRequestException("maxRetryDelay must be greater than or equal to initialRetryDelay");
        }
    }

    public RelayResponse toResponse(Relay relay, String rawSecret) {
        boolean sigEnabled = relay.getSignatureSecret() != null && !relay.getSignatureSecret().isBlank();
        return new RelayResponse(
                relay.getId(),
                relay.getName(),
                relay.getDestinationUrl(),
                Boolean.TRUE.equals(relay.getEnabled()),
                "/hook/" + relay.getId(),
                sigEnabled,
                relay.getSignatureHeader(),
                relay.getMaxAttempts(),
                relay.getInitialRetryDelay(),
                relay.getMaxRetryDelay(),
                relay.getRetentionDuration(),
                relay.getCreatedAt(),
                relay.getUpdatedAt(),
                rawSecret);
    }
}
