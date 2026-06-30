package com.company.oms.integration.imports.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ImportStatusResponseDto(
        UUID importId,
        String status,
        UUID batchId,
        String channel,
        String externalOrderId,
        UUID correlationId,
        Instant acceptedAt,
        Instant processedAt,
        String errorCode,
        String errorMessage
) {
}
