package com.company.oms.platform.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class OutboxRepositoryAdapter implements OutboxRepository {

    private final OutboxJpaRepository jpaRepository;

    public OutboxRepositoryAdapter(OutboxJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public void save(OutboxEntry entry) {
        jpaRepository.save(OutboxJpaEntity.from(entry));
    }

    @Override
    @Transactional
    public List<OutboxEntry> findUnsent(int batchSize) {
        return jpaRepository.findUnsentForUpdate(batchSize).stream()
                .map(this::toEntry)
                .toList();
    }

    @Override
    @Transactional
    public void markSent(UUID id, Instant sentAt) {
        OutboxJpaEntity entity = jpaRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Outbox entry not found: " + id));
        entity.setSentAt(sentAt);
        jpaRepository.save(entity);
    }

    @Override
    @Transactional
    public void markFailed(UUID id, String error) {
        OutboxJpaEntity entity = jpaRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Outbox entry not found: " + id));
        entity.setRetryCount((short) (entity.getRetryCount() + 1));
        entity.setLastError(error);
        jpaRepository.save(entity);
    }

    private OutboxEntry toEntry(OutboxJpaEntity entity) {
        return new OutboxEntry(
                entity.getId(),
                entity.getAggregateType(),
                entity.getAggregateId(),
                entity.getEventType(),
                entity.getPayload(),
                entity.getCorrelationId(),
                entity.getCreatedAt(),
                entity.getSentAt(),
                entity.getRetryCount(),
                entity.getLastError());
    }
}
