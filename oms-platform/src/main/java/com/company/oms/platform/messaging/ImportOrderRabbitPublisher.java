package com.company.oms.platform.messaging;

import com.company.oms.shared.messaging.ImportOrderMessage;

/**
 * Publishes typed import-order messages to RabbitMQ.
 */
public interface ImportOrderRabbitPublisher {

    void publish(ImportOrderMessage message);
}
