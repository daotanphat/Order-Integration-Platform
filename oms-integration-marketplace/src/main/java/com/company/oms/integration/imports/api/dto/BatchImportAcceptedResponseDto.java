package com.company.oms.integration.imports.api.dto;

import java.time.Instant;
import java.util.UUID;

public record BatchImportAcceptedResponseDto(
        UUID batchId,
        String status,
        String statusUrl,
        UUID correlationId,
        int totalOrders,
        Instant acceptedAt
) {
}
