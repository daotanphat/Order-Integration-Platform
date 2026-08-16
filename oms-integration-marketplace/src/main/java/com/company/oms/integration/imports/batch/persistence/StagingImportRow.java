package com.company.oms.integration.imports.batch.persistence;

import java.util.List;
import java.util.UUID;

/**
 * One staging row awaiting promotion to an OMS order.
 */
public record StagingImportRow(
        UUID batchId,
        int rowNum,
        String rawDataJson,
        String validationStatus,
        String errorMessage
) {
}
