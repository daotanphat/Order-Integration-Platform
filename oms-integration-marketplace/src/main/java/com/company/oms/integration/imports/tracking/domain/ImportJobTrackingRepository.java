package com.company.oms.integration.imports.tracking.domain;

import java.util.Optional;
import java.util.UUID;

public interface ImportJobTrackingRepository {

    ImportJobTracking save(ImportJobTracking tracking);

    Optional<ImportJobTracking> findById(UUID id);

    Optional<ImportJobTracking> findByBatchId(UUID batchId);
}
