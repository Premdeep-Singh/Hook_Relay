package com.hookrelay.repository;

import com.hookrelay.model.DeliveryAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.UUID;

public interface DeliveryAttemptRepository
        extends JpaRepository<DeliveryAttempt, UUID>, JpaSpecificationExecutor<DeliveryAttempt> {

    List<DeliveryAttempt> findByEventIdOrderByAttemptNumberAsc(UUID eventId);

    long countBySuccessfulTrue();

    long countBySuccessfulFalse();
}
