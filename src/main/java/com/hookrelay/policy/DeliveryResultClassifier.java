package com.hookrelay.policy;

import org.springframework.stereotype.Component;

import java.net.http.HttpHeaders;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

@Component
public class DeliveryResultClassifier {

    public Outcome classifyHttpStatus(int statusCode) {
        if (statusCode >= 200 && statusCode < 300) {
            return Outcome.SUCCESS;
        }
        if (statusCode == 408 || statusCode == 429 || (statusCode >= 500 && statusCode < 600)) {
            return Outcome.RETRYABLE_FAILURE;
        }
        // 3xx (redirects disabled) and other 4xx responses are permanent failures.
        return Outcome.PERMANENT_FAILURE;
    }

    public Optional<Long> parseRetryAfterMillis(HttpHeaders headers) {
        if (headers == null) {
            return Optional.empty();
        }
        Optional<String> raw = headers.firstValue("Retry-After");
        if (raw.isEmpty() || raw.get().isBlank()) {
            return Optional.empty();
        }
        String value = raw.get().trim();
        try {
            long seconds = Long.parseLong(value);
            if (seconds >= 0) {
                return Optional.of(seconds * 1000L);
            }
            return Optional.empty();
        } catch (NumberFormatException ignored) {
            // Try HTTP-date format
        }
        try {
            ZonedDateTime retryTime = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME);
            long millis = Duration.between(Instant.now(), retryTime.toInstant()).toMillis();
            return millis >= 0 ? Optional.of(millis) : Optional.of(0L);
        } catch (DateTimeParseException ignored) {
            return Optional.empty();
        }
    }

    public enum Outcome {
        SUCCESS,
        RETRYABLE_FAILURE,
        PERMANENT_FAILURE
    }
}
