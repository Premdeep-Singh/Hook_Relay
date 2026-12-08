package com.hookrelay.unit;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.exception.UnauthorizedWebhookException;
import com.hookrelay.model.Relay;
import com.hookrelay.security.WebhookAuthenticator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookAuthenticatorTest {

    private WebhookAuthenticator authenticator;
    private Relay relay;
    private String rawSecret;

    @BeforeEach
    void setUp() {
        HookRelayProperties properties = new HookRelayProperties();
        properties.getSecurity().setMaxClockSkewSeconds(300);
        authenticator = new WebhookAuthenticator(properties);

        rawSecret = authenticator.generateSecret();
        relay = new Relay();
        relay.setAuthenticationSecretHash(authenticator.hashSecret(rawSecret));
    }

    @Test
    void authenticatesWithSecretHeaderOrBearerToken() {
        byte[] payload = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);

        MockHttpServletRequest reqHeader = new MockHttpServletRequest();
        reqHeader.addHeader(WebhookAuthenticator.SECRET_HEADER, rawSecret);
        assertThatCode(() -> authenticator.authenticate(relay, reqHeader, payload)).doesNotThrowAnyException();

        MockHttpServletRequest reqBearer = new MockHttpServletRequest();
        reqBearer.addHeader("Authorization", "Bearer " + rawSecret);
        assertThatCode(() -> authenticator.authenticate(relay, reqBearer, payload)).doesNotThrowAnyException();
    }

    @Test
    void rejectsMissingOrInvalidSecret() {
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);

        MockHttpServletRequest missing = new MockHttpServletRequest();
        assertThatThrownBy(() -> authenticator.authenticate(relay, missing, payload))
                .isInstanceOf(UnauthorizedWebhookException.class);

        MockHttpServletRequest wrong = new MockHttpServletRequest();
        wrong.addHeader(WebhookAuthenticator.SECRET_HEADER, "wrong_secret");
        assertThatThrownBy(() -> authenticator.authenticate(relay, wrong, payload))
                .isInstanceOf(UnauthorizedWebhookException.class);
    }

    @Test
    void verifiesOptionalHmacSignatureAndTimestampSkew() {
        String sigSecret = "signing-key-12345";
        relay.setSignatureHeader("X-Hub-Signature-256");
        relay.setSignatureSecret(sigSecret);

        byte[] payload = "{\"event\":\"paid\"}".getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(Instant.now().getEpochSecond());
        byte[] signedInput = (ts + "." + "{\"event\":\"paid\"}").getBytes(StandardCharsets.UTF_8);
        String expectedSig = "sha256=" + authenticator.computeHmacSha256Hex(sigSecret, signedInput);

        MockHttpServletRequest validReq = new MockHttpServletRequest();
        validReq.addHeader(WebhookAuthenticator.SECRET_HEADER, rawSecret);
        validReq.addHeader(WebhookAuthenticator.TIMESTAMP_HEADER, ts);
        validReq.addHeader("X-Hub-Signature-256", expectedSig);
        assertThatCode(() -> authenticator.authenticate(relay, validReq, payload)).doesNotThrowAnyException();

        MockHttpServletRequest staleReq = new MockHttpServletRequest();
        String staleTs = String.valueOf(Instant.now().minusSeconds(600).getEpochSecond());
        staleReq.addHeader(WebhookAuthenticator.SECRET_HEADER, rawSecret);
        staleReq.addHeader(WebhookAuthenticator.TIMESTAMP_HEADER, staleTs);
        staleReq.addHeader("X-Hub-Signature-256", expectedSig);
        assertThatThrownBy(() -> authenticator.authenticate(relay, staleReq, payload))
                .isInstanceOf(UnauthorizedWebhookException.class)
                .hasMessageContaining("skew");

        assertThat(rawSecret).startsWith("hr_sec_");
    }
}
