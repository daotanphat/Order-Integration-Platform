package com.company.oms.integration.imports.batch.model;

import java.util.UUID;

/**
 * One order row within a bulk import job.
 */
public record BatchImportOrderItem(
        int rowNum,
        UUID importId,
        String rawPayloadJson
) {
}
