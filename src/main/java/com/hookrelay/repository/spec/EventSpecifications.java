package com.hookrelay.repository.spec;

import com.hookrelay.model.EventStatus;
import com.hookrelay.model.WebhookEvent;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.hibernate.query.criteria.JpaExpression;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class EventSpecifications {

    private EventSpecifications() {
    }

    public static Specification<WebhookEvent> filterBy(
            UUID relayId,
            EventStatus status,
            Instant from,
            Instant to,
            String search
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (relayId != null) {
                predicates.add(cb.equal(root.get("relayId"), relayId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("receivedAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("receivedAt"), to));
            }
            if (search != null && !search.isBlank()) {
                String trimmed = search.trim();
                String lowerSearch = trimmed.toLowerCase(Locale.ROOT);
                String pattern = "%" + lowerSearch + "%";
                List<Predicate> orPredicates = new ArrayList<>();
                orPredicates.add(cb.like(cb.lower(root.get("destinationUrl")), pattern));
                orPredicates.add(cb.like(cb.lower(cb.coalesce(root.get("failureReason"), "")), pattern));
                orPredicates.add(cb.like(cb.lower(cb.coalesce(root.get("claimedBy"), "")), pattern));

                if (cb instanceof HibernateCriteriaBuilder hcb && root.get("id") instanceof JpaExpression<?> idExpr) {
                    orPredicates.add(cb.like(cb.lower(hcb.cast(idExpr, String.class)), pattern));
                } else {
                    try {
                        orPredicates.add(cb.equal(root.get("id"), UUID.fromString(trimmed)));
                    } catch (IllegalArgumentException ignored) {
                        // Not a UUID literal
                    }
                }

                List<EventStatus> matchingStatuses = new ArrayList<>();
                for (EventStatus candidate : EventStatus.values()) {
                    if (candidate.name().toLowerCase(Locale.ROOT).contains(lowerSearch)) {
                        matchingStatuses.add(candidate);
                    }
                }
                if (!matchingStatuses.isEmpty()) {
                    orPredicates.add(root.get("status").in(matchingStatuses));
                }

                predicates.add(cb.or(orPredicates.toArray(new Predicate[0])));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
