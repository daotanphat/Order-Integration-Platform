package com.company.oms.integration.imports.adapter.inbound.messaging;

import com.company.oms.shared.messaging.ImportOrderMessage;
import com.company.oms.integration.imports.application.ImportOrderConsumerHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class NoOpImportOrderConsumerHandler implements ImportOrderConsumerHandler {

    private static final Logger log = LoggerFactory.getLogger(NoOpImportOrderConsumerHandler.class);

    @Override
    public void handle(ImportOrderMessage message) {
        log.info(
                "Received import job message importId={} orderKey={} retryCount={} messageType={}",
                message.importId(),
                message.orderKey(),
                message.retryCount(),
                message.messageType());
    }
}
