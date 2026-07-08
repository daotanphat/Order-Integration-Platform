package com.company.oms.integration.imports.adapter.inbound.messaging;

import java.io.IOException;

import com.company.oms.integration.imports.application.ImportOrderConsumerHandler;
import com.company.oms.platform.config.RabbitMqConsumerConfig;
import com.company.oms.platform.messaging.ImportOrderMessageAcknowledgementHandler;
import com.company.oms.shared.messaging.ImportOrderMessage;
import com.rabbitmq.client.Channel;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBean(ConnectionFactory.class)
@ConditionalOnProperty(
        prefix = "oms.rabbitmq.consumer.import-accepted",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class ImportOrderAcceptedListener {

    private final ImportOrderConsumerHandler consumerHandler;
    private final ImportOrderMessageAcknowledgementHandler acknowledgementHandler;

    public ImportOrderAcceptedListener(
            ImportOrderConsumerHandler consumerHandler,
            ImportOrderMessageAcknowledgementHandler acknowledgementHandler) {
        this.consumerHandler = consumerHandler;
        this.acknowledgementHandler = acknowledgementHandler;
    }

    @RabbitListener(
            queues = "${oms.rabbitmq.import-accepted-queue}",
            containerFactory = RabbitMqConsumerConfig.IMPORT_ACCEPTED_LISTENER_CONTAINER_FACTORY)
    public void onImportOrderAccepted(
            ImportOrderMessage message,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        try {
            if (message.correlationId() != null) {
                MDC.put("correlationId", message.correlationId().toString());
            }
            MDC.put("importId", message.importId().toString());

            acknowledgementHandler.handleDelivery(
                    message,
                    () -> consumerHandler.handle(message),
                    channel,
                    deliveryTag);
        } finally {
            MDC.remove("correlationId");
            MDC.remove("importId");
        }
    }
}
