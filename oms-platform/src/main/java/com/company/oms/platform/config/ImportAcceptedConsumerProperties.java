package com.company.oms.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "oms.rabbitmq.consumer.import-accepted")
public record ImportAcceptedConsumerProperties(
        boolean enabled,
        int concurrency,
        int maxConcurrency,
        int prefetch,
        int maxRetryAttempts
) {
}
