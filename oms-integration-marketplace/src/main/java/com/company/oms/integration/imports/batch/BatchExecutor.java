package com.company.oms.integration.imports.batch;

import com.company.oms.integration.imports.batch.config.BatchImportProperties;
import com.company.oms.integration.imports.batch.failure.ChunkErrorClassifier;
import com.company.oms.integration.imports.batch.failure.ChunkFailureCategory;
import com.company.oms.integration.imports.batch.failure.ChunkFailureLedger;
import com.company.oms.integration.imports.batch.failure.ChunkFailureStatus;
import com.company.oms.integration.imports.batch.failure.BatchFailureStrategy;
import com.company.oms.integration.imports.batch.logging.BatchImportLogging;
import com.company.oms.integration.imports.batch.metrics.BatchImportMetrics;
import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.model.BatchChunkResult;
import com.company.oms.integration.imports.batch.model.BatchImportExecutionResult;
import com.company.oms.integration.imports.batch.model.BatchImportJob;
import com.company.oms.integration.imports.batch.persistence.BatchInsertRepository;
import com.company.oms.integration.imports.batch.transaction.BatchTransactionStrategy;
import com.company.oms.integration.imports.tracking.application.ImportJobTrackingService;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Executes bulk import jobs chunk-by-chunk with isolated transactions
 * and category-based failure handling.
 */
@Component
public class BatchExecutor {

    private static final Logger log = LoggerFactory.getLogger(BatchExecutor.class);

    private final BatchSplitter batchSplitter;
    private final BatchInsertRepository batchInsertRepository;
    private final BatchTransactionStrategy transactionStrategy;
    private final BatchFailureStrategy failureStrategy;
    private final BatchImportMetrics metrics;
    private final ImportJobTrackingService importJobTrackingService;
    private final ChunkErrorClassifier errorClassifier;
    private final ChunkFailureLedger failureLedger;
    private final BatchImportProperties properties;

    public BatchExecutor(
            BatchSplitter batchSplitter,
            BatchInsertRepository batchInsertRepository,
            BatchTransactionStrategy transactionStrategy,
            BatchFailureStrategy failureStrategy,
            BatchImportMetrics metrics,
            ImportJobTrackingService importJobTrackingService,
            ChunkErrorClassifier errorClassifier,
            ChunkFailureLedger failureLedger,
            BatchImportProperties properties) {
        this.batchSplitter = batchSplitter;
        this.batchInsertRepository = batchInsertRepository;
        this.transactionStrategy = transactionStrategy;
        this.failureStrategy = failureStrategy;
        this.metrics = metrics;
        this.importJobTrackingService = importJobTrackingService;
        this.errorClassifier = errorClassifier;
        this.failureLedger = failureLedger;
        this.properties = properties;
    }

    public BatchImportExecutionResult execute(BatchImportJob job) {
        importJobTrackingService.markProcessing(job.importJobId());
        Timer.Sample jobTimer = metrics.startJobTimer();
        List<BatchChunk> chunks = batchSplitter.split(job.importJobId(), job.orders());
        BatchImportLogging.logJobStart(job, chunks.size());

        List<BatchChunkResult> chunkResults = new ArrayList<>();
        int successfulChunks = 0;
        int failedChunks = 0;
        int rowsInserted = 0;
        boolean stopRemaining = false;

        for (int i = 0; i < chunks.size(); i++) {
            if (stopRemaining) {
                BatchChunk skipped = chunks.get(i);
                failedChunks++;
                chunkResults.add(BatchChunkResult.failure(
                        skipped.chunkIndex(),
                        skipped.size(),
                        "Skipped due to prior FATAL chunk failure"));
                continue;
            }

            BatchChunk chunk = chunks.get(i);
            ChunkExecutionOutcome outcome = executeChunk(chunk);
            chunkResults.add(outcome.result());

            if (outcome.result().success()) {
                successfulChunks++;
                rowsInserted += outcome.result().rowsInserted();
                continue;
            }

            FailureDisposition disposition = handleFailure(chunk, outcome.exception());
            if (disposition.countAsSuccess()) {
                successfulChunks++;
                // Replace last result with success-sized zero insert for skip semantics
                chunkResults.set(
                        chunkResults.size() - 1,
                        BatchChunkResult.success(chunk.chunkIndex(), 0));
            } else {
                failedChunks++;
                failureStrategy.onChunkFailure(chunk, outcome.exception());
            }

            if (disposition.stopRemaining()) {
                stopRemaining = true;
                log.error(
                        "FATAL chunk failure importJobId={} chunkIndex={} — remaining chunks will not run",
                        chunk.importJobId(),
                        chunk.chunkIndex());
            } else if (!failureStrategy.shouldContinueAfterChunkFailure(chunk, outcome.exception())
                    && disposition.category() != ChunkFailureCategory.CONFLICT) {
                break;
            }
        }

        BatchImportExecutionResult result = new BatchImportExecutionResult(
                job.importJobId(),
                job.orders().size(),
                chunks.size(),
                successfulChunks,
                failedChunks,
                rowsInserted,
                List.copyOf(chunkResults));

        metrics.recordJobCompleted(job.importJobId(), result, jobTimer);
        BatchImportLogging.logJobComplete(result);
        importJobTrackingService.completeFromExecution(job.importJobId(), result);
        return result;
    }

    private FailureDisposition handleFailure(BatchChunk chunk, Exception exception) {
        ChunkFailureCategory category = errorClassifier.classify(exception);
        String errorCode = category.name();
        String errorMessage = exception == null ? "unknown" : exception.getMessage();

        return switch (category) {
            case CONFLICT -> {
                failureLedger.record(
                        chunk,
                        category,
                        ChunkFailureStatus.RESOLVED_SKIPPED,
                        errorCode,
                        errorMessage,
                        null,
                        properties.retryMaxAttempts().shortValue());
                log.info(
                        "CONFLICT chunk skipped importJobId={} chunkIndex={}",
                        chunk.importJobId(),
                        chunk.chunkIndex());
                yield new FailureDisposition(category, true, false);
            }
            case RETRYABLE -> {
                Instant nextRetry = Instant.now().plus(properties.delayForAttempt(0));
                failureLedger.record(
                        chunk,
                        category,
                        ChunkFailureStatus.PENDING_RETRY,
                        errorCode,
                        errorMessage,
                        nextRetry,
                        properties.retryMaxAttempts().shortValue());
                yield new FailureDisposition(category, false, false);
            }
            case DATA -> {
                failureLedger.record(
                        chunk,
                        category,
                        ChunkFailureStatus.AWAITING_FIX,
                        errorCode,
                        errorMessage,
                        null,
                        properties.retryMaxAttempts().shortValue());
                yield new FailureDisposition(category, false, false);
            }
            case FATAL -> {
                failureLedger.record(
                        chunk,
                        category,
                        ChunkFailureStatus.BLOCKED,
                        errorCode,
                        errorMessage,
                        null,
                        properties.retryMaxAttempts().shortValue());
                yield new FailureDisposition(category, false, true);
            }
        };
    }

    private ChunkExecutionOutcome executeChunk(BatchChunk chunk) {
        long startedAt = System.nanoTime();
        BatchImportLogging.logChunkStart(chunk);
        try {
            int inserted = transactionStrategy.executeInNewTransaction(() -> batchInsertRepository.insertChunk(chunk));
            metrics.recordChunkSuccess(chunk, System.nanoTime() - startedAt);
            BatchImportLogging.logChunkSuccess(chunk, inserted);
            return new ChunkExecutionOutcome(
                    BatchChunkResult.success(chunk.chunkIndex(), inserted),
                    null);
        } catch (Exception ex) {
            metrics.recordChunkFailure(chunk, System.nanoTime() - startedAt);
            return new ChunkExecutionOutcome(
                    BatchChunkResult.failure(chunk.chunkIndex(), chunk.size(), ex.getMessage()),
                    ex);
        }
    }

    private record ChunkExecutionOutcome(BatchChunkResult result, Exception exception) {
    }

    private record FailureDisposition(
            ChunkFailureCategory category, boolean countAsSuccess, boolean stopRemaining) {
    }
}
