package com.hookrelay.unit;

import com.hookrelay.policy.DeliveryResultClassifier;
import com.hookrelay.policy.DeliveryResultClassifier.Outcome;
import org.junit.jupiter.api.Test;

import java.net.http.HttpHeaders;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryResultClassifierTest {

    private final DeliveryResultClassifier classifier = new DeliveryResultClassifier();

    @Test
    void classifiesSuccessRetryableAndPermanentHttpStatuses() {
        assertThat(classifier.classifyHttpStatus(200)).isEqualTo(Outcome.SUCCESS);
        assertThat(classifier.classifyHttpStatus(202)).isEqualTo(Outcome.SUCCESS);
        assertThat(classifier.classifyHttpStatus(204)).isEqualTo(Outcome.SUCCESS);

        assertThat(classifier.classifyHttpStatus(408)).isEqualTo(Outcome.RETRYABLE_FAILURE);
        assertThat(classifier.classifyHttpStatus(429)).isEqualTo(Outcome.RETRYABLE_FAILURE);
        assertThat(classifier.classifyHttpStatus(500)).isEqualTo(Outcome.RETRYABLE_FAILURE);
        assertThat(classifier.classifyHttpStatus(503)).isEqualTo(Outcome.RETRYABLE_FAILURE);

        assertThat(classifier.classifyHttpStatus(301)).isEqualTo(Outcome.PERMANENT_FAILURE);
        assertThat(classifier.classifyHttpStatus(302)).isEqualTo(Outcome.PERMANENT_FAILURE);
        assertThat(classifier.classifyHttpStatus(400)).isEqualTo(Outcome.PERMANENT_FAILURE);
        assertThat(classifier.classifyHttpStatus(401)).isEqualTo(Outcome.PERMANENT_FAILURE);
        assertThat(classifier.classifyHttpStatus(404)).isEqualTo(Outcome.PERMANENT_FAILURE);
        assertThat(classifier.classifyHttpStatus(422)).isEqualTo(Outcome.PERMANENT_FAILURE);
    }

    @Test
    void parsesNumericAndHttpDateRetryAfterHeaders() {
        HttpHeaders numericHeaders = HttpHeaders.of(Map.of("Retry-After", List.of("30")), (k, v) -> true);
        assertThat(classifier.parseRetryAfterMillis(numericHeaders)).contains(30_000L);

        HttpHeaders negativeHeaders = HttpHeaders.of(Map.of("Retry-After", List.of("-5")), (k, v) -> true);
        assertThat(classifier.parseRetryAfterMillis(negativeHeaders)).isEmpty();

        String futureDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
                ZonedDateTime.now(ZoneOffset.UTC).plusSeconds(20));
        HttpHeaders dateHeaders = HttpHeaders.of(Map.of("Retry-After", List.of(futureDate)), (k, v) -> true);
        Optional<Long> parsed = classifier.parseRetryAfterMillis(dateHeaders);
        assertThat(parsed).isPresent();
        assertThat(parsed.get()).isBetween(15_000L, 25_000L);

        HttpHeaders invalidHeaders = HttpHeaders.of(Map.of("Retry-After", List.of("not-a-date")), (k, v) -> true);
        assertThat(classifier.parseRetryAfterMillis(invalidHeaders)).isEmpty();
    }
}
