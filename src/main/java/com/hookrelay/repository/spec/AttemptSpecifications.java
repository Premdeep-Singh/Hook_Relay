package com.hookrelay.repository.spec;

import com.hookrelay.model.DeliveryAttempt;
import com.hookrelay.model.WebhookEvent;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.hibernate.query.criteria.JpaExpression;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class AttemptSpecifications {

    private AttemptSpecifications() {
    }

    public static Specification<DeliveryAttempt> filterBy(
            UUID eventId,
            UUID relayId,
            Boolean successful,
            Integer statusCode,
            Instant from,
            Instant to,
            String search
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (eventId != null) {
                predicates.add(cb.equal(root.get("eventId"), eventId));
            }
            if (relayId != null) {
                Subquery<UUID> sub = query.subquery(UUID.class);
                Root<WebhookEvent> eventRoot = sub.from(WebhookEvent.class);
                sub.select(eventRoot.get("id")).where(cb.equal(eventRoot.get("relayId"), relayId));
                predicates.add(root.get("eventId").in(sub));
            }
            if (successful != null) {
                predicates.add(cb.equal(root.get("successful"), successful));
            }
            if (statusCode != null) {
                predicates.add(cb.equal(root.get("responseStatusCode"), statusCode));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("attemptedAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("attemptedAt"), to));
            }
            if (search != null && !search.isBlank()) {
                String trimmed = search.trim();
                String pattern = "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
                List<Predicate> orPredicates = new ArrayList<>();
                orPredicates.add(cb.like(cb.lower(cb.coalesce(root.get("errorMessage"), "")), pattern));

                if (cb instanceof HibernateCriteriaBuilder hcb && root.get("eventId") instanceof JpaExpression<?> eventIdExpr) {
                    orPredicates.add(cb.like(cb.lower(hcb.cast(eventIdExpr, String.class)), pattern));
                } else {
                    try {
                        orPredicates.add(cb.equal(root.get("eventId"), UUID.fromString(trimmed)));
                    } catch (IllegalArgumentException ignored) {
                        // Not a UUID literal
                    }
                }
                try {
                    orPredicates.add(cb.equal(root.get("responseStatusCode"), Integer.parseInt(trimmed)));
                } catch (NumberFormatException ignored) {
                    // Not an integer HTTP code
                }

                predicates.add(cb.or(orPredicates.toArray(new Predicate[0])));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
