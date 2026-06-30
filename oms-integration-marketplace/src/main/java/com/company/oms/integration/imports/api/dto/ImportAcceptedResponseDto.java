package com.company.oms.integration.imports.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ImportAcceptedResponseDto(
        UUID importId,
        String status,
        String statusUrl,
        UUID correlationId,
        Instant acceptedAt
) {
}
