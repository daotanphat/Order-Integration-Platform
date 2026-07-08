package com.company.oms.integration.imports.tracking.adapter.outbound.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportJobTrackingJpaRepository extends JpaRepository<ImportJobTrackingJpaEntity, UUID> {

    Optional<ImportJobTrackingJpaEntity> findByBatchId(UUID batchId);
}
