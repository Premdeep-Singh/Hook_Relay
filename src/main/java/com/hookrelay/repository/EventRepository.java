package com.hookrelay.repository;

import com.hookrelay.model.EventStatus;
import com.hookrelay.model.WebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface EventRepository extends JpaRepository<WebhookEvent, UUID>, JpaSpecificationExecutor<WebhookEvent> {

    long countByStatus(EventStatus status);

    long countByStatusIn(Collection<EventStatus> statuses);

    @Query(value = """
            UPDATE webhook_events
            SET status = 'PROCESSING',
                claimed_by = :claimToken,
                lease_expires_at = :leaseExpiresAt
            WHERE id IN (
                SELECT id
                FROM webhook_events
                WHERE status IN ('PENDING', 'RETRY_SCHEDULED')
                  AND next_attempt_at <= :now
                  AND expires_at > :now
                ORDER BY next_attempt_at ASC, received_at ASC
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            )
            RETURNING *
            """, nativeQuery = true)
    List<WebhookEvent> claimEligibleEvents(
            @Param("claimToken") String claimToken,
            @Param("now") Instant now,
            @Param("leaseExpiresAt") Instant leaseExpiresAt,
            @Param("batchSize") int batchSize
    );

    @Modifying
    @Query("""
            UPDATE WebhookEvent e
            SET e.status = com.hookrelay.model.EventStatus.DELIVERED,
                e.attemptCount = :attemptCount,
                e.lastAttemptAt = :lastAttemptAt,
                e.deliveredAt = :deliveredAt,
                e.claimedBy = null,
                e.leaseExpiresAt = null,
                e.failureReason = null
            WHERE e.id = :eventId
              AND e.status = com.hookrelay.model.EventStatus.PROCESSING
              AND e.claimedBy = :claimToken
            """)
    int markDeliveredIfClaimed(
            @Param("eventId") UUID eventId,
            @Param("claimToken") String claimToken,
            @Param("attemptCount") int attemptCount,
            @Param("lastAttemptAt") Instant lastAttemptAt,
            @Param("deliveredAt") Instant deliveredAt
    );

    @Modifying
    @Query("""
            UPDATE WebhookEvent e
            SET e.status = com.hookrelay.model.EventStatus.RETRY_SCHEDULED,
                e.attemptCount = :attemptCount,
                e.lastAttemptAt = :lastAttemptAt,
                e.nextAttemptAt = :nextAttemptAt,
                e.claimedBy = null,
                e.leaseExpiresAt = null,
                e.failureReason = :failureReason
            WHERE e.id = :eventId
              AND e.status = com.hookrelay.model.EventStatus.PROCESSING
              AND e.claimedBy = :claimToken
            """)
    int markRetryScheduledIfClaimed(
            @Param("eventId") UUID eventId,
            @Param("claimToken") String claimToken,
            @Param("attemptCount") int attemptCount,
            @Param("lastAttemptAt") Instant lastAttemptAt,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("failureReason") String failureReason
    );

    @Modifying
    @Query("""
            UPDATE WebhookEvent e
            SET e.status = com.hookrelay.model.EventStatus.DEAD_LETTER,
                e.attemptCount = :attemptCount,
                e.lastAttemptAt = :lastAttemptAt,
                e.claimedBy = null,
                e.leaseExpiresAt = null,
                e.failureReason = :failureReason
            WHERE e.id = :eventId
              AND e.status = com.hookrelay.model.EventStatus.PROCESSING
              AND e.claimedBy = :claimToken
            """)
    int markDeadLetterIfClaimed(
            @Param("eventId") UUID eventId,
            @Param("claimToken") String claimToken,
            @Param("attemptCount") int attemptCount,
            @Param("lastAttemptAt") Instant lastAttemptAt,
            @Param("failureReason") String failureReason
    );

    @Modifying
    @Query("""
            UPDATE WebhookEvent e
            SET e.status = com.hookrelay.model.EventStatus.DEAD_LETTER,
                e.attemptCount = e.attemptCount + 1,
                e.claimedBy = null,
                e.leaseExpiresAt = null,
                e.failureReason = 'Processing lease expired and retry or retention limit exhausted'
            WHERE e.status = com.hookrelay.model.EventStatus.PROCESSING
              AND e.leaseExpiresAt IS NOT NULL
              AND e.leaseExpiresAt < :now
              AND (e.expiresAt <= :now OR e.attemptCount + 1 >= e.maxAttempts)
            """)
    int moveExhaustedExpiredLeasesToDeadLetter(@Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE WebhookEvent e
            SET e.status = com.hookrelay.model.EventStatus.RETRY_SCHEDULED,
                e.attemptCount = e.attemptCount + 1,
                e.nextAttemptAt = :now,
                e.claimedBy = null,
                e.leaseExpiresAt = null,
                e.failureReason = 'Processing lease expired; scheduled for recovery'
            WHERE e.status = com.hookrelay.model.EventStatus.PROCESSING
              AND e.leaseExpiresAt IS NOT NULL
              AND e.leaseExpiresAt < :now
              AND e.expiresAt > :now
              AND e.attemptCount + 1 < e.maxAttempts
            """)
    int recoverExpiredLeases(@Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE WebhookEvent e
            SET e.status = com.hookrelay.model.EventStatus.DEAD_LETTER,
                e.failureReason = 'Event retention period exceeded'
            WHERE e.status IN (com.hookrelay.model.EventStatus.PENDING, com.hookrelay.model.EventStatus.RETRY_SCHEDULED)
              AND e.expiresAt <= :now
            """)
    int expireQueuedEvents(@Param("now") Instant now);

    @Modifying
    @Query("""
            DELETE FROM WebhookEvent e
            WHERE e.status = com.hookrelay.model.EventStatus.DELIVERED
              AND e.deliveredAt IS NOT NULL
              AND e.deliveredAt < :cutoff
            """)
    int deleteDeliveredBefore(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("""
            DELETE FROM WebhookEvent e
            WHERE e.status = com.hookrelay.model.EventStatus.DEAD_LETTER
              AND e.receivedAt < :cutoff
            """)
    int deleteDeadLetterBefore(@Param("cutoff") Instant cutoff);
}
