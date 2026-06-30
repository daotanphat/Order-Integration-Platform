package com.company.oms.integration.imports.domain.model;

import java.time.Instant;
import java.util.UUID;

public record ImportBatch(
        UUID id,
        UUID apiClientId,
        String idempotencyKey,
        String source,
        ImportBatchStatus status,
        int totalRows,
        int acceptedRows,
        UUID correlationId,
        Instant createdAt,
        Instant completedAt
) {
}
