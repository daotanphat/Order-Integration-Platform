package com.company.oms.platform.outbox;

import java.time.Instant;
import java.util.List;

import com.company.oms.platform.messaging.OutboxMessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);
    private static final int BATCH_SIZE = 50;

    private final OutboxRepository outboxRepository;
    private final OutboxMessagePublisher messagePublisher;

    public OutboxPoller(OutboxRepository outboxRepository, OutboxMessagePublisher messagePublisher) {
        this.outboxRepository = outboxRepository;
        this.messagePublisher = messagePublisher;
    }

    @Scheduled(fixedDelayString = "${oms.outbox.poll-interval-ms:1000}")
    @Transactional
    public void pollAndPublish() {
        List<OutboxEntry> entries = outboxRepository.findUnsent(BATCH_SIZE);
        for (OutboxEntry entry : entries) {
            try {
                messagePublisher.publish(entry);
                outboxRepository.markSent(entry.id(), Instant.now());
            } catch (Exception ex) {
                log.warn("Failed to publish outbox entry {}: {}", entry.id(), ex.getMessage());
                outboxRepository.markFailed(entry.id(), ex.getMessage());
            }
        }
    }
}
