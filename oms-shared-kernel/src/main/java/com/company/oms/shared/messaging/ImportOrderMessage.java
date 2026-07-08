package com.company.oms.shared.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * Canonical AMQP message body for order import commands.
 * Serialized to JSON and published to {@code oms.ingest} exchange.
 */
public record ImportOrderMessage(
        UUID messageId,
        String messageType,
        Instant occurredAt,
        UUID correlationId,
        String orderKey,
        UUID importId,
        int retryCount,
        ImportOrderCommandPayload payload
) {
}
