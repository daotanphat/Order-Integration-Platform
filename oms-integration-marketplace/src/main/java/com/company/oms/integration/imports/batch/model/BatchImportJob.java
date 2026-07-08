package com.company.oms.integration.imports.batch.model;

import java.util.List;
import java.util.UUID;

/**
 * Bulk import processing unit containing 1,000–20,000 orders.
 */
public record BatchImportJob(
        UUID importJobId,
        List<BatchImportOrderItem> orders
) {
}
