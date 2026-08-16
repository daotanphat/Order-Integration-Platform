package com.company.oms.integration.imports.batch.failure;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.company.oms.integration.imports.batch.config.BatchImportProperties;
import com.company.oms.integration.imports.batch.failure.persistence.BatchChunkFailureJpaEntity;
import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.persistence.BatchInsertRepository;
import com.company.oms.integration.imports.batch.transaction.BatchTransactionStrategy;

@Service
public class ChunkFailureRetryService {

    private static final Logger log = LoggerFactory.getLogger(ChunkFailureRetryService.class);

    private final ChunkFailureLedger failureLedger;
    private final ChunkErrorClassifier errorClassifier;
    private final BatchInsertRepository batchInsertRepository;
    private final BatchTransactionStrategy transactionStrategy;
    private final BatchImportProperties properties;

    public ChunkFailureRetryService(
            ChunkFailureLedger failureLedger,
            ChunkErrorClassifier errorClassifier,
            BatchInsertRepository batchInsertRepository,
            BatchTransactionStrategy transactionStrategy,
            BatchImportProperties properties) {
        this.failureLedger = failureLedger;
        this.errorClassifier = errorClassifier;
        this.batchInsertRepository = batchInsertRepository;
        this.transactionStrategy = transactionStrategy;
        this.properties = properties;
    }

    public void processDueRetries() {
        List<BatchChunkFailureJpaEntity> due = failureLedger.findDueRetries(Instant.now());
        for (BatchChunkFailureJpaEntity failure : due) {
            retryOne(failure);
        }
    }

    private void retryOne(BatchChunkFailureJpaEntity failure) {
        BatchChunk chunk = failureLedger.toChunk(failure);
        log.info(
                "Retrying chunk failure id={} importJobId={} chunkIndex={} attempt={}",
                failure.getId(),
                failure.getImportJobId(),
                failure.getChunkIndex(),
                failure.getAttemptCount());
        try {
            transactionStrategy.executeInNewTransaction(() -> batchInsertRepository.insertChunk(chunk));
            failureLedger.markResolved(failure.getId());
            log.info("Chunk failure resolved id={}", failure.getId());
        } catch (Exception ex) {
            ChunkFailureCategory category = errorClassifier.classify(ex);
            String message = ex.getMessage();
            if (category == ChunkFailureCategory.CONFLICT) {
                failureLedger.markResolved(failure.getId());
                log.info("Chunk failure resolved as CONFLICT skip id={}", failure.getId());
                return;
            }
            if (category == ChunkFailureCategory.RETRYABLE) {
                failureLedger.scheduleNextRetry(
                        failure.getId(),
                        category.name(),
                        message,
                        properties.delayForAttempt(failure.getAttemptCount() + 1));
                return;
            }
            if (category == ChunkFailureCategory.DATA) {
                failureLedger.markExhausted(failure.getId(), category.name(), message);
                // Re-label: store as awaiting fix by updating — markExhausted is enough for export filter
                // Include EXHAUSTED in DATA export; optionally could set AWAITING_FIX via dedicated method
                return;
            }
            // FATAL or other
            failureLedger.markExhausted(failure.getId(), category.name(), message);
            log.error("Chunk retry blocked/exhausted id={} category={}", failure.getId(), category);
        }
    }
}
