package com.hookrelay.security;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.exception.UnauthorizedWebhookException;
import com.hookrelay.model.Relay;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Component
public class WebhookAuthenticator {

    public static final String SECRET_HEADER = "X-Hook-Secret";
    public static final String DEFAULT_SIGNATURE_HEADER = "X-Hook-Signature-256";
    public static final String TIMESTAMP_HEADER = "X-Hook-Timestamp";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final HookRelayProperties properties;

    public WebhookAuthenticator(HookRelayProperties properties) {
        this.properties = properties;
    }

    public String generateSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return "hr_sec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hashSecret(String rawSecret) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawSecret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public void authenticate(Relay relay, HttpServletRequest request, byte[] rawPayload) {
        String presentedSecret = extractSecret(request);
        if (presentedSecret == null || presentedSecret.isBlank()) {
            throw new UnauthorizedWebhookException("Missing webhook authentication secret");
        }

        String presentedHash = hashSecret(presentedSecret);
        if (!constantTimeEquals(presentedHash, relay.getAuthenticationSecretHash())) {
            throw new UnauthorizedWebhookException("Invalid webhook authentication secret");
        }

        if (relay.getSignatureSecret() != null && !relay.getSignatureSecret().isBlank()) {
            verifyHmacSignature(relay, request, rawPayload);
        }
    }

    private void verifyHmacSignature(Relay relay, HttpServletRequest request, byte[] rawPayload) {
        String headerName = (relay.getSignatureHeader() != null && !relay.getSignatureHeader().isBlank())
                ? relay.getSignatureHeader()
                : DEFAULT_SIGNATURE_HEADER;
        String presentedSignature = request.getHeader(headerName);
        if (presentedSignature == null || presentedSignature.isBlank()) {
            throw new UnauthorizedWebhookException("Missing required webhook signature header: " + headerName);
        }

        String normalizedPresented = presentedSignature.trim();
        if (normalizedPresented.regionMatches(true, 0, "sha256=", 0, 7)) {
            normalizedPresented = normalizedPresented.substring(7);
        }

        String timestampHeader = request.getHeader(TIMESTAMP_HEADER);
        byte[] signedInput = rawPayload;
        if (timestampHeader != null && !timestampHeader.isBlank()) {
            long timestampSeconds;
            try {
                timestampSeconds = Long.parseLong(timestampHeader.trim());
            } catch (NumberFormatException ex) {
                throw new UnauthorizedWebhookException("Invalid X-Hook-Timestamp header");
            }
            long skew = Math.abs(Instant.now().getEpochSecond() - timestampSeconds);
            if (skew > properties.getSecurity().getMaxClockSkewSeconds()) {
                throw new UnauthorizedWebhookException("Webhook signature timestamp outside allowed skew window");
            }
            byte[] prefix = (timestampHeader.trim() + ".").getBytes(StandardCharsets.UTF_8);
            signedInput = new byte[prefix.length + rawPayload.length];
            System.arraycopy(prefix, 0, signedInput, 0, prefix.length);
            System.arraycopy(rawPayload, 0, signedInput, prefix.length, rawPayload.length);
        }

        String expectedHex = computeHmacSha256Hex(relay.getSignatureSecret(), signedInput);
        if (!constantTimeEquals(expectedHex, normalizedPresented.toLowerCase())) {
            throw new UnauthorizedWebhookException("Invalid webhook HMAC signature");
        }
    }

    public String computeHmacSha256Hex(String secret, byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signature = mac.doFinal(payload);
            return HexFormat.of().formatHex(signature);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }

    private String extractSecret(HttpServletRequest request) {
        String headerSecret = request.getHeader(SECRET_HEADER);
        if (headerSecret != null && !headerSecret.isBlank()) {
            return headerSecret.trim();
        }
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authHeader.substring(7).trim();
        }
        return null;
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }
}
