package com.company.oms.integration.imports.application;

import com.company.oms.shared.messaging.ImportOrderMessage;

/**
 * Processes accepted import-order messages from RabbitMQ (Zone B).
 */
public interface ImportOrderConsumerHandler {

    void handle(ImportOrderMessage message);
}
