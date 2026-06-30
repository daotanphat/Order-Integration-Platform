package com.company.oms.integration.imports.domain.repository;

import java.util.Optional;
import java.util.UUID;

import com.company.oms.integration.imports.domain.model.ImportBatch;

public interface ImportBatchRepository {

    ImportBatch save(ImportBatch batch);

    Optional<ImportBatch> findById(UUID id);

    Optional<ImportBatch> findByApiClientIdAndIdempotencyKey(UUID apiClientId, String idempotencyKey);
}
