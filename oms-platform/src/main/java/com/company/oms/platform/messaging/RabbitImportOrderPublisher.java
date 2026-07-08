package com.company.oms.platform.messaging;

import com.company.oms.platform.config.RabbitMqProperties;
import com.company.oms.shared.messaging.ImportOrderMessage;
import com.company.oms.shared.messaging.MessageHeaders;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class RabbitImportOrderPublisher implements ImportOrderRabbitPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqProperties rabbitMqProperties;

    public RabbitImportOrderPublisher(RabbitTemplate rabbitTemplate, RabbitMqProperties rabbitMqProperties) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitMqProperties = rabbitMqProperties;
    }

    @Override
    public void publish(ImportOrderMessage message) {
        CorrelationData correlationData = new CorrelationData(message.messageId().toString());

        Boolean confirmed = rabbitTemplate.invoke(operations -> {
            operations.convertAndSend(
                    rabbitMqProperties.ingestExchange(),
                    rabbitMqProperties.importOrderAcceptedRoutingKey(),
                    message,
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
                        properties.setHeader(MessageHeaders.RETRY_COUNT, message.retryCount());
                        return msg;
                    },
                    correlationData);
            if (!rabbitMqProperties.publisherConfirms()) {
                return true;
            }
            return operations.waitForConfirms(rabbitMqProperties.publisherConfirmTimeoutMs());
        });

        if (!Boolean.TRUE.equals(confirmed)) {
            throw new AmqpException("Publisher confirm not received for message " + message.messageId());
        }
    }
}
