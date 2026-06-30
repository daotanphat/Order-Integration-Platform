package com.company.oms.integration.imports.domain.model;

import java.time.Instant;
import java.util.UUID;

import com.company.oms.shared.domain.Channel;

public record ImportJob(
        UUID id,
        UUID batchId,
        UUID apiClientId,
        Channel channel,
        String idempotencyKey,
        String externalOrderId,
        String rawPayloadJson,
        ImportJobStatus status,
        UUID correlationId,
        Instant createdAt,
        Instant updatedAt
) {
}
