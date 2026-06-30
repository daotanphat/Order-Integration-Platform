package com.company.oms.integration.imports.adapter.outbound.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportBatchJpaRepository extends JpaRepository<ImportBatchJpaEntity, UUID> {

    Optional<ImportBatchJpaEntity> findByApiClientIdAndIdempotencyKey(UUID apiClientId, String idempotencyKey);
}
