package com.company.oms.integration.imports.batch.failure;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.imports.batch.failure.persistence.BatchChunkFailureJpaEntity;
import com.company.oms.integration.imports.batch.failure.persistence.BatchChunkFailureJpaRepository;
import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.model.BatchImportOrderItem;

@Service
public class ChunkFailureLedger {

    private static final TypeReference<List<BatchImportOrderItem>> ITEMS_TYPE = new TypeReference<>() {};

    private final BatchChunkFailureJpaRepository repository;
    private final ObjectMapper objectMapper;

    public ChunkFailureLedger(BatchChunkFailureJpaRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BatchChunkFailureJpaEntity record(
            BatchChunk chunk,
            ChunkFailureCategory category,
            ChunkFailureStatus status,
            String errorCode,
            String errorMessage,
            Instant nextRetryAt,
            short maxAttempts) {
        Instant now = Instant.now();
        BatchChunkFailureJpaEntity entity = new BatchChunkFailureJpaEntity();
        entity.setId(UUID.randomUUID());
        entity.setImportJobId(chunk.importJobId());
        entity.setChunkIndex(chunk.chunkIndex());
        entity.setFromRow(chunk.fromRowInclusive());
        entity.setToRow(chunk.toRowExclusive());
        entity.setCategory(category);
        entity.setStatus(status);
        entity.setAttemptCount((short) 0);
        entity.setMaxAttempts(maxAttempts);
        entity.setNextRetryAt(nextRetryAt);
        entity.setErrorCode(errorCode);
        entity.setErrorMessage(truncate(errorMessage, 2000));
        entity.setChunkPayloadJson(writePayload(chunk.items()));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return repository.saveAndFlush(entity);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markResolved(UUID failureId) {
        BatchChunkFailureJpaEntity entity = repository.findById(failureId).orElseThrow();
        entity.setStatus(ChunkFailureStatus.RESOLVED);
        entity.setNextRetryAt(null);
        entity.setUpdatedAt(Instant.now());
        repository.saveAndFlush(entity);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void scheduleNextRetry(UUID failureId, String errorCode, String errorMessage, Duration delay) {
        BatchChunkFailureJpaEntity entity = repository.findById(failureId).orElseThrow();
        short nextAttempt = (short) (entity.getAttemptCount() + 1);
        entity.setAttemptCount(nextAttempt);
        if (nextAttempt >= entity.getMaxAttempts()) {
            entity.setStatus(ChunkFailureStatus.EXHAUSTED);
            entity.setNextRetryAt(null);
        } else {
            entity.setStatus(ChunkFailureStatus.PENDING_RETRY);
            entity.setNextRetryAt(Instant.now().plus(delay));
        }
        entity.setErrorCode(errorCode);
        entity.setErrorMessage(truncate(errorMessage, 2000));
        entity.setUpdatedAt(Instant.now());
        repository.saveAndFlush(entity);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markExhausted(UUID failureId, String errorCode, String errorMessage) {
        BatchChunkFailureJpaEntity entity = repository.findById(failureId).orElseThrow();
        entity.setStatus(ChunkFailureStatus.EXHAUSTED);
        entity.setNextRetryAt(null);
        entity.setErrorCode(errorCode);
        entity.setErrorMessage(truncate(errorMessage, 2000));
        entity.setUpdatedAt(Instant.now());
        repository.saveAndFlush(entity);
    }

    @Transactional(readOnly = true)
    public List<BatchChunkFailureJpaEntity> findDueRetries(Instant now) {
        return repository.findDueRetries(now);
    }

    @Transactional(readOnly = true)
    public List<BatchChunkFailureJpaEntity> findDataFailures(UUID importJobId) {
        return repository.findByImportJobIdAndCategoryAndStatusIn(
                importJobId,
                ChunkFailureCategory.DATA,
                List.of(ChunkFailureStatus.AWAITING_FIX, ChunkFailureStatus.EXHAUSTED));
    }

    public BatchChunk toChunk(BatchChunkFailureJpaEntity entity) {
        List<BatchImportOrderItem> items = readPayload(entity.getChunkPayloadJson());
        return new BatchChunk(
                entity.getImportJobId(),
                entity.getChunkIndex(),
                entity.getFromRow(),
                entity.getToRow(),
                items);
    }

    private String writePayload(List<BatchImportOrderItem> items) {
        try {
            return objectMapper.writeValueAsString(items);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize chunk payload", ex);
        }
    }

    private List<BatchImportOrderItem> readPayload(String json) {
        try {
            return objectMapper.readValue(json, ITEMS_TYPE);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize chunk payload", ex);
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
