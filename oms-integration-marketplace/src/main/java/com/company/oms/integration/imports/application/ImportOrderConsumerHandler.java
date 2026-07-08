package com.company.oms.integration.imports.application;

import com.company.oms.shared.messaging.ImportOrderMessage;

/**
 * Processes accepted import-order messages from RabbitMQ.
 * Business logic is implemented in a later phase.
 */
public interface ImportOrderConsumerHandler {

    void handle(ImportOrderMessage message);
}
