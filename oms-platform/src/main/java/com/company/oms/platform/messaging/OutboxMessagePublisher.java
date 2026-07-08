package com.company.oms.platform.messaging;

import com.company.oms.platform.outbox.OutboxEntry;
import com.company.oms.shared.messaging.EventTypes;
import com.company.oms.shared.messaging.ImportOrderMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class OutboxMessagePublisher {

    private final ImportOrderRabbitPublisher importOrderRabbitPublisher;
    private final ObjectMapper objectMapper;

    public OutboxMessagePublisher(
            ImportOrderRabbitPublisher importOrderRabbitPublisher,
            ObjectMapper objectMapper) {
        this.importOrderRabbitPublisher = importOrderRabbitPublisher;
        this.objectMapper = objectMapper;
    }

    public void publish(OutboxEntry entry) {
        if (EventTypes.IMPORT_ORDER_COMMAND_V1.equals(entry.eventType())) {
            ImportOrderMessage message = deserializeImportOrderMessage(entry);
            importOrderRabbitPublisher.publish(message);
            return;
        }
        throw new IllegalStateException("Unsupported outbox event type: " + entry.eventType());
    }

    private ImportOrderMessage deserializeImportOrderMessage(OutboxEntry entry) {
        try {
            return objectMapper.readValue(entry.payloadJson(), ImportOrderMessage.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize outbox payload for entry " + entry.id(), ex);
        }
    }
}
