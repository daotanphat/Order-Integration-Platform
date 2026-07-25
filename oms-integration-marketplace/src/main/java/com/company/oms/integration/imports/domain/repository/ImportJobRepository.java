package com.company.oms.integration.imports.domain.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.integration.imports.domain.model.ImportJobStatus;

public interface ImportJobRepository {

    ImportJob save(ImportJob job);

    Optional<ImportJob> findById(UUID id);

    Optional<ImportJob> findByApiClientIdAndIdempotencyKey(UUID apiClientId, String idempotencyKey);

    void updateStatus(
            UUID id,
            ImportJobStatus status,
            String errorCode,
            String errorMessage,
            Instant processedAt);
}
