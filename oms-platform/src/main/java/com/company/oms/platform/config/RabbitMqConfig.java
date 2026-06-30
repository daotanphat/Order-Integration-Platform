package com.company.oms.platform.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(RabbitMqProperties.class)
public class RabbitMqConfig {

    private static final String DEAD_LETTER_ARG = "x-dead-letter-exchange";
    private static final String DEAD_LETTER_ROUTING_KEY_ARG = "x-dead-letter-routing-key";
    private static final String MESSAGE_TTL_ARG = "x-message-ttl";

    @Bean
    public Declarables omsRabbitTopology(RabbitMqProperties properties) {
        List<Declarable> declarables = new ArrayList<>();

        DirectExchange ingestExchange = ExchangeBuilder
                .directExchange(properties.ingestExchange())
                .durable(true)
                .build();
        DirectExchange ingestDelayExchange = ExchangeBuilder
                .directExchange(properties.ingestDelayExchange())
                .durable(true)
                .build();
        DirectExchange processingExchange = ExchangeBuilder
                .directExchange(properties.processingExchange())
                .durable(true)
                .build();
        TopicExchange eventsExchange = ExchangeBuilder
                .topicExchange(properties.eventsExchange())
                .durable(true)
                .build();
        DirectExchange deadLetterExchange = ExchangeBuilder
                .directExchange(properties.deadLetterExchange())
                .durable(true)
                .build();

        declarables.add(ingestExchange);
        declarables.add(ingestDelayExchange);
        declarables.add(processingExchange);
        declarables.add(eventsExchange);
        declarables.add(deadLetterExchange);

        Queue importAcceptedQueue = deadLetterQueue(
                properties.importAcceptedQueue(),
                properties.deadLetterExchange(),
                "dlq." + properties.importAcceptedQueue());
        declarables.add(importAcceptedQueue);
        declarables.add(BindingBuilder
                .bind(importAcceptedQueue)
                .to(ingestExchange)
                .with("import.order.accepted"));

        Queue importRetry5sQueue = delayRetryQueue(
                properties.importRetry5sQueue(),
                properties.importRetry5sTtlMs(),
                properties.ingestExchange(),
                "import.order.accepted");
        Queue importRetry30sQueue = delayRetryQueue(
                properties.importRetry30sQueue(),
                properties.importRetry30sTtlMs(),
                properties.ingestExchange(),
                "import.order.accepted");
        Queue importRetry300sQueue = delayRetryQueue(
                properties.importRetry300sQueue(),
                properties.importRetry300sTtlMs(),
                properties.ingestExchange(),
                "import.order.accepted");

        declarables.add(importRetry5sQueue);
        declarables.add(importRetry30sQueue);
        declarables.add(importRetry300sQueue);
        declarables.add(BindingBuilder.bind(importRetry5sQueue).to(ingestDelayExchange).with("import.order.retry.5s"));
        declarables.add(BindingBuilder.bind(importRetry30sQueue).to(ingestDelayExchange).with("import.order.retry.30s"));
        declarables.add(BindingBuilder.bind(importRetry300sQueue).to(ingestDelayExchange).with("import.order.retry.300s"));

        for (int shard = 0; shard < properties.processingShardCount(); shard++) {
            String queueName = "oms.order.process-" + shard;
            Queue processingQueue = deadLetterQueue(
                    queueName,
                    properties.deadLetterExchange(),
                    "dlq." + queueName);
            declarables.add(processingQueue);
            declarables.add(BindingBuilder
                    .bind(processingQueue)
                    .to(processingExchange)
                    .with("shard." + shard));
        }

        Queue orderEventsQueue = deadLetterQueue(
                properties.orderEventsQueue(),
                properties.deadLetterExchange(),
                "dlq." + properties.orderEventsQueue());
        Queue inventoryEventsQueue = deadLetterQueue(
                properties.inventoryEventsQueue(),
                properties.deadLetterExchange(),
                "dlq." + properties.inventoryEventsQueue());
        Queue integrationOutboundQueue = deadLetterQueue(
                properties.integrationOutboundQueue(),
                properties.deadLetterExchange(),
                "dlq." + properties.integrationOutboundQueue());
        Queue analyticsProjectionQueue = deadLetterQueue(
                properties.analyticsProjectionQueue(),
                properties.deadLetterExchange(),
                "dlq." + properties.analyticsProjectionQueue());

        declarables.add(orderEventsQueue);
        declarables.add(inventoryEventsQueue);
        declarables.add(integrationOutboundQueue);
        declarables.add(analyticsProjectionQueue);

        declarables.add(BindingBuilder.bind(orderEventsQueue).to(eventsExchange).with("order.*"));
        declarables.add(BindingBuilder.bind(inventoryEventsQueue).to(eventsExchange).with("inventory.*"));
        declarables.add(BindingBuilder.bind(integrationOutboundQueue).to(eventsExchange).with("integration.*"));
        declarables.add(BindingBuilder.bind(analyticsProjectionQueue).to(eventsExchange).with("order.*"));
        declarables.add(BindingBuilder.bind(analyticsProjectionQueue).to(eventsExchange).with("inventory.*"));
        declarables.add(BindingBuilder.bind(analyticsProjectionQueue).to(eventsExchange).with("fulfillment.*"));

        Queue dlqImportAccepted = deadLetterQueue("oms.dlq.import.accepted", null, null);
        declarables.add(dlqImportAccepted);
        declarables.add(BindingBuilder
                .bind(dlqImportAccepted)
                .to(deadLetterExchange)
                .with("dlq." + properties.importAcceptedQueue()));

        Queue dlqOrderProcess = deadLetterQueue("oms.dlq.order.process", null, null);
        declarables.add(dlqOrderProcess);
        declarables.add(BindingBuilder
                .bind(dlqOrderProcess)
                .to(deadLetterExchange)
                .with("dlq.oms.order.process-0"));

        return new Declarables(declarables);
    }

    private static Queue deadLetterQueue(String queueName, String deadLetterExchange, String deadLetterRoutingKey) {
        QueueBuilder builder = QueueBuilder.durable(queueName);
        if (deadLetterExchange != null) {
            builder.withArgument(DEAD_LETTER_ARG, deadLetterExchange);
            builder.withArgument(DEAD_LETTER_ROUTING_KEY_ARG, deadLetterRoutingKey);
        }
        return builder.build();
    }

    private static Queue delayRetryQueue(
            String queueName,
            long ttlMs,
            String deadLetterExchange,
            String deadLetterRoutingKey) {
        return QueueBuilder.durable(queueName)
                .withArgument(MESSAGE_TTL_ARG, ttlMs)
                .withArgument(DEAD_LETTER_ARG, deadLetterExchange)
                .withArgument(DEAD_LETTER_ROUTING_KEY_ARG, deadLetterRoutingKey)
                .build();
    }
}
