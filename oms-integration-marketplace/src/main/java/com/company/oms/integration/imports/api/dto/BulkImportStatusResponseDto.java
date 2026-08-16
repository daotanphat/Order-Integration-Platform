package com.company.oms.integration.imports.api.dto;

import java.time.Instant;
import java.util.UUID;

public record BulkImportStatusResponseDto(
        UUID jobId,
        UUID batchId,
        String status,
        int totalOrders,
        int processedOrders,
        int successfulOrders,
        int failedOrders,
        String errorCode,
        String errorMessage,
        String failuresExportUrl,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt
) {
}
