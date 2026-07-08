package com.company.oms.platform.messaging;

import com.company.oms.shared.messaging.ImportOrderMessage;
import com.company.oms.shared.messaging.PermanentImportProcessingException;
import com.company.oms.shared.messaging.TransientImportProcessingException;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Applies manual ACK/NACK decisions and routes transient failures to delay queues.
 */
@Component
public class ImportOrderMessageAcknowledgementHandler {

    private static final Logger log = LoggerFactory.getLogger(ImportOrderMessageAcknowledgementHandler.class);

    private final ImportOrderRetryPublisher retryPublisher;

    public ImportOrderMessageAcknowledgementHandler(ImportOrderRetryPublisher retryPublisher) {
        this.retryPublisher = retryPublisher;
    }

    public void handleDelivery(
            ImportOrderMessage message,
            Runnable processingAction,
            Channel channel,
            long deliveryTag) throws IOException {
        try {
            processingAction.run();
            channel.basicAck(deliveryTag, false);
            log.debug("Acknowledged import message importId={} deliveryTag={}", message.importId(), deliveryTag);
        } catch (TransientImportProcessingException ex) {
            handleTransientFailure(message, channel, deliveryTag, ex);
        } catch (PermanentImportProcessingException ex) {
            deadLetter(channel, deliveryTag, message, ex);
        } catch (Exception ex) {
            deadLetter(channel, deliveryTag, message, ex);
        }
    }

    private void handleTransientFailure(
            ImportOrderMessage message,
            Channel channel,
            long deliveryTag,
            TransientImportProcessingException ex) throws IOException {
        log.warn(
                "Transient import processing failure importId={} retryCount={}: {}",
                message.importId(),
                message.retryCount(),
                ex.getMessage());
        try {
            retryPublisher.scheduleRetry(message);
            channel.basicAck(deliveryTag, false);
            log.info(
                    "Scheduled import retry importId={} nextRetryCount={}",
                    message.importId(),
                    message.retryCount() + 1);
        } catch (PermanentImportProcessingException maxRetriesEx) {
            deadLetter(channel, deliveryTag, message, maxRetriesEx);
        }
    }

    private void deadLetter(Channel channel, long deliveryTag, ImportOrderMessage message, Exception ex)
            throws IOException {
        log.error(
                "Dead-lettering import message importId={} retryCount={}: {}",
                message.importId(),
                message.retryCount(),
                ex.getMessage());
        channel.basicNack(deliveryTag, false, false);
    }
}
