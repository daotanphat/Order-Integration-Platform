package com.company.oms.platform.config;

import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Listener container factory for import-order consumers with manual acknowledgement.
 */
@Configuration
@EnableConfigurationProperties(ImportAcceptedConsumerProperties.class)
@ConditionalOnBean(ConnectionFactory.class)
public class RabbitMqConsumerConfig {

    public static final String IMPORT_ACCEPTED_LISTENER_CONTAINER_FACTORY = "importAcceptedListenerContainerFactory";

    @Bean(name = IMPORT_ACCEPTED_LISTENER_CONTAINER_FACTORY)
    public SimpleRabbitListenerContainerFactory importAcceptedListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            Jackson2JsonMessageConverter rabbitMessageConverter,
            ImportAcceptedConsumerProperties consumerProperties) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setMessageConverter(rabbitMessageConverter);
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(consumerProperties.prefetch());
        factory.setConcurrentConsumers(consumerProperties.concurrency());
        factory.setMaxConcurrentConsumers(consumerProperties.maxConcurrency());
        factory.setDefaultRequeueRejected(false);
        return factory;
    }
}
