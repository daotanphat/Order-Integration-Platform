package com.company.oms.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "oms.rabbitmq")
public record RabbitMqProperties(
        String ingestExchange,
        String importOrderAcceptedRoutingKey,
        String importAcceptedQueue,
        String ingestDelayExchange,
        String processingExchange,
        String eventsExchange,
        String deadLetterExchange,
        String importRetry5sQueue,
        String importRetry30sQueue,
        String importRetry300sQueue,
        String orderEventsQueue,
        String inventoryEventsQueue,
        String integrationOutboundQueue,
        String analyticsProjectionQueue,
        int processingShardCount,
        long importRetry5sTtlMs,
        long importRetry30sTtlMs,
        long importRetry300sTtlMs,
        boolean publisherConfirms,
        long publisherConfirmTimeoutMs
) {
}
