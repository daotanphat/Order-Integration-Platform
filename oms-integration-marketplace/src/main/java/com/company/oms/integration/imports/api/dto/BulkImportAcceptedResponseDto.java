package com.company.oms.integration.imports.api.dto;

import java.time.Instant;
import java.util.UUID;

public record BulkImportAcceptedResponseDto(
        UUID jobId,
        String status,
        String statusUrl,
        UUID correlationId,
        int totalOrders,
        Instant acceptedAt
) {
}
