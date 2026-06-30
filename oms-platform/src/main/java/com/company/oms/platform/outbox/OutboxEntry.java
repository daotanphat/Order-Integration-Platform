package com.company.oms.platform.outbox;

import java.time.Instant;
import java.util.UUID;

public record OutboxEntry(
        UUID id,
        String aggregateType,
        UUID aggregateId,
        String eventType,
        String payloadJson,
        UUID correlationId,
        Instant createdAt,
        Instant sentAt,
        short retryCount,
        String lastError
) {

    public static OutboxEntry newEntry(
            UUID id,
            String aggregateType,
            UUID aggregateId,
            String eventType,
            String payloadJson,
            UUID correlationId) {
        return new OutboxEntry(
                id,
                aggregateType,
                aggregateId,
                eventType,
                payloadJson,
                correlationId,
                Instant.now(),
                null,
                (short) 0,
                null);
    }
}
