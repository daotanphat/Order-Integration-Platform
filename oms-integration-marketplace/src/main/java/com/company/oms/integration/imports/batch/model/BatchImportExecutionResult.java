package com.company.oms.integration.imports.batch.model;

import java.util.List;
import java.util.UUID;

public record BatchImportExecutionResult(
        UUID importJobId,
        int totalOrders,
        int totalChunks,
        int successfulChunks,
        int failedChunks,
        int rowsInserted,
        List<BatchChunkResult> chunkResults
) {
    public boolean isFullySuccessful() {
        return failedChunks == 0;
    }
}
