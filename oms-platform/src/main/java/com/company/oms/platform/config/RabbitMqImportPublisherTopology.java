package com.company.oms.platform.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declares the RabbitMQ objects required by the import-order publisher:
 * exchange → routing key → queue.
 */
@Configuration
public class RabbitMqImportPublisherTopology {

    private static final String DEAD_LETTER_EXCHANGE_ARG = "x-dead-letter-exchange";
    private static final String DEAD_LETTER_ROUTING_KEY_ARG = "x-dead-letter-routing-key";

    @Bean
    public Declarables importPublisherTopology(RabbitMqProperties properties) {
        DirectExchange ingestExchange = ExchangeBuilder
                .directExchange(properties.ingestExchange())
                .durable(true)
                .build();

        Queue importAcceptedQueue = QueueBuilder
                .durable(properties.importAcceptedQueue())
                .withArgument(DEAD_LETTER_EXCHANGE_ARG, properties.deadLetterExchange())
                .withArgument(DEAD_LETTER_ROUTING_KEY_ARG, "dlq." + properties.importAcceptedQueue())
                .build();

        Binding importAcceptedBinding = BindingBuilder
                .bind(importAcceptedQueue)
                .to(ingestExchange)
                .with(properties.importOrderAcceptedRoutingKey());

        return new Declarables(ingestExchange, importAcceptedQueue, importAcceptedBinding);
    }
}
