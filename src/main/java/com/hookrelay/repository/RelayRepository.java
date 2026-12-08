package com.hookrelay.repository;

import com.hookrelay.model.Relay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RelayRepository extends JpaRepository<Relay, UUID> {

    Optional<Relay> findByName(String name);

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, UUID id);

    long countByEnabledTrue();
}
