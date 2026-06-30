package com.company.oms.integration.imports.api.dto;

import java.time.Instant;
import java.util.UUID;

public record BatchImportStatusResponseDto(
        UUID batchId,
        String status,
        int totalOrders,
        int acceptedOrders,
        UUID correlationId,
        Instant acceptedAt,
        Instant completedAt
) {
}
