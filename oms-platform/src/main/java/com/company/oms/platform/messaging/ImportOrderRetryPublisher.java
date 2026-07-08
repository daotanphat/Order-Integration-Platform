package com.company.oms.platform.messaging;

import com.company.oms.platform.config.ImportAcceptedConsumerProperties;
import com.company.oms.platform.config.RabbitMqProperties;
import com.company.oms.shared.messaging.ImportOrderMessage;
import com.company.oms.shared.messaging.MessageHeaders;
import com.company.oms.shared.messaging.PermanentImportProcessingException;
import com.company.oms.shared.messaging.RoutingKeys;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * Republishes failed import messages to TTL delay queues for staged retry.
 */
@Component
public class ImportOrderRetryPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqProperties rabbitMqProperties;
    private final ImportAcceptedConsumerProperties consumerProperties;

    public ImportOrderRetryPublisher(
            RabbitTemplate rabbitTemplate,
            RabbitMqProperties rabbitMqProperties,
            ImportAcceptedConsumerProperties consumerProperties) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitMqProperties = rabbitMqProperties;
        this.consumerProperties = consumerProperties;
    }

    public void scheduleRetry(ImportOrderMessage message) {
        int nextRetryCount = message.retryCount() + 1;
        if (nextRetryCount >= consumerProperties.maxRetryAttempts()) {
            throw new PermanentImportProcessingException(
                    "Max retry attempts reached for importId=" + message.importId());
        }

        String delayRoutingKey = resolveDelayRoutingKey(nextRetryCount);
        ImportOrderMessage retriedMessage = new ImportOrderMessage(
                message.messageId(),
                message.messageType(),
                message.occurredAt(),
                message.correlationId(),
                message.orderKey(),
                message.importId(),
                nextRetryCount,
                message.payload());

        rabbitTemplate.convertAndSend(
                rabbitMqProperties.ingestDelayExchange(),
                delayRoutingKey,
                retriedMessage,
                msg -> {
                    MessageProperties properties = msg.getMessageProperties();
                    properties.setMessageId(message.messageId().toString());
                    if (message.correlationId() != null) {
                        properties.setCorrelationId(message.correlationId().toString());
                    }
                    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                    properties.setHeader(MessageHeaders.EVENT_TYPE, message.messageType());
                    properties.setHeader(MessageHeaders.AGGREGATE_TYPE, MessageHeaders.AGGREGATE_TYPE_IMPORT_JOB);
                    properties.setHeader(MessageHeaders.AGGREGATE_ID, message.importId().toString());
                    properties.setHeader(MessageHeaders.IMPORT_ID, message.importId().toString());
                    properties.setHeader(MessageHeaders.ORDER_KEY, message.orderKey());
                    properties.setHeader(MessageHeaders.RETRY_COUNT, nextRetryCount);
                    return msg;
                });
    }

    private static String resolveDelayRoutingKey(int nextRetryCount) {
        return switch (nextRetryCount) {
            case 1 -> RoutingKeys.IMPORT_ORDER_RETRY_5S;
            case 2 -> RoutingKeys.IMPORT_ORDER_RETRY_30S;
            case 3 -> RoutingKeys.IMPORT_ORDER_RETRY_300S;
            default -> throw new PermanentImportProcessingException(
                    "No delay routing key configured for retryCount=" + nextRetryCount);
        };
    }
}
