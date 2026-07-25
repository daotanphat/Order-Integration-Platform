package com.company.oms.platform.processed;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ProcessedEventRepositoryAdapter implements ProcessedEventRepository {

    private final ProcessedEventJpaRepository jpaRepository;

    public ProcessedEventRepositoryAdapter(ProcessedEventJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean exists(UUID eventId, String consumerName) {
        return jpaRepository.existsById(new ProcessedEventId(eventId, consumerName));
    }

    @Override
    @Transactional
    public void markProcessed(UUID eventId, String consumerName) {
        ProcessedEventJpaEntity entity = new ProcessedEventJpaEntity();
        entity.setEventId(eventId);
        entity.setConsumerName(consumerName);
        entity.setProcessedAt(Instant.now());
        jpaRepository.save(entity);
    }
}
