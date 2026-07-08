package com.company.oms.integration.imports.batch.model;

import java.util.List;
import java.util.UUID;

/**
 * A contiguous slice of orders processed in a single transaction.
 */
public record BatchChunk(
        UUID importJobId,
        int chunkIndex,
        int fromRowInclusive,
        int toRowExclusive,
        List<BatchImportOrderItem> items
) {
    public int size() {
        return items.size();
    }
}
