package com.company.oms.integration.imports.batch;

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
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Executes bulk import jobs chunk-by-chunk with isolated transactions.
 */
@Component
public class BatchExecutor {

    private final BatchSplitter batchSplitter;
    private final BatchInsertRepository batchInsertRepository;
    private final BatchTransactionStrategy transactionStrategy;
    private final BatchFailureStrategy failureStrategy;
    private final BatchImportMetrics metrics;
    private final ImportJobTrackingService importJobTrackingService;

    public BatchExecutor(
            BatchSplitter batchSplitter,
            BatchInsertRepository batchInsertRepository,
            BatchTransactionStrategy transactionStrategy,
            BatchFailureStrategy failureStrategy,
            BatchImportMetrics metrics,
            ImportJobTrackingService importJobTrackingService) {
        this.batchSplitter = batchSplitter;
        this.batchInsertRepository = batchInsertRepository;
        this.transactionStrategy = transactionStrategy;
        this.failureStrategy = failureStrategy;
        this.metrics = metrics;
        this.importJobTrackingService = importJobTrackingService;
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

        for (BatchChunk chunk : chunks) {
            ChunkExecutionOutcome outcome = executeChunk(chunk);
            chunkResults.add(outcome.result());
            if (outcome.result().success()) {
                successfulChunks++;
                rowsInserted += outcome.result().rowsInserted();
            } else {
                failedChunks++;
                failureStrategy.onChunkFailure(chunk, outcome.exception());
                if (!failureStrategy.shouldContinueAfterChunkFailure(chunk, outcome.exception())) {
                    break;
                }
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
}
