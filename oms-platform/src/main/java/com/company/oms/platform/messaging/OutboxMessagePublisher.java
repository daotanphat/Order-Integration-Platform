package com.company.oms.platform.messaging;

import com.company.oms.platform.config.RabbitMqProperties;
import com.company.oms.platform.outbox.OutboxEntry;
import com.company.oms.shared.messaging.RoutingKeys;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class OutboxMessagePublisher {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqProperties rabbitMqProperties;

    public OutboxMessagePublisher(RabbitTemplate rabbitTemplate, RabbitMqProperties rabbitMqProperties) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitMqProperties = rabbitMqProperties;
    }

    public void publish(OutboxEntry entry) {
        String routingKey = resolveRoutingKey(entry.eventType());
        Message message = MessageBuilder.withBody(entry.payloadJson().getBytes())
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(entry.id().toString())
                .setCorrelationId(entry.correlationId() != null ? entry.correlationId().toString() : null)
                .setHeader("x-event-type", entry.eventType())
                .setHeader("x-aggregate-id", entry.aggregateId().toString())
                .build();
        rabbitTemplate.send(rabbitMqProperties.ingestExchange(), routingKey, message);
    }

    private String resolveRoutingKey(String eventType) {
        if (com.company.oms.shared.messaging.EventTypes.IMPORT_ORDER_COMMAND_V1.equals(eventType)) {
            return RoutingKeys.IMPORT_ORDER_ACCEPTED;
        }
        return eventType;
    }
}
