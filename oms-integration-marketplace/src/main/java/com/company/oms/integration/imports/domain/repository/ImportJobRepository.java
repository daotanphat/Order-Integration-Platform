package com.company.oms.integration.imports.domain.repository;

import java.util.Optional;
import java.util.UUID;

import com.company.oms.integration.imports.domain.model.ImportJob;

public interface ImportJobRepository {

    ImportJob save(ImportJob job);

    Optional<ImportJob> findById(UUID id);

    Optional<ImportJob> findByApiClientIdAndIdempotencyKey(UUID apiClientId, String idempotencyKey);
}
