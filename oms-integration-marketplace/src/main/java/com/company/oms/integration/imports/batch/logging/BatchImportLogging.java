package com.company.oms.integration.imports.batch.logging;

import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.model.BatchImportExecutionResult;
import com.company.oms.integration.imports.batch.model.BatchImportJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

public final class BatchImportLogging {

    private static final Logger log = LoggerFactory.getLogger(BatchImportLogging.class);

    private BatchImportLogging() {
    }

    public static void logJobStart(BatchImportJob job, int chunkCount) {
        log.info(
                "batch.import.job.start importJobId={} orderCount={} chunkCount={}",
                job.importJobId(),
                job.orders().size(),
                chunkCount);
    }

    public static void logChunkStart(BatchChunk chunk) {
        log.info(
                "batch.import.chunk.start importJobId={} chunkIndex={} fromRow={} toRow={} size={}",
                chunk.importJobId(),
                chunk.chunkIndex(),
                chunk.fromRowInclusive(),
                chunk.toRowExclusive(),
                chunk.size());
    }

    public static void logChunkSuccess(BatchChunk chunk, int rowsInserted) {
        log.info(
                "batch.import.chunk.success importJobId={} chunkIndex={} rowsInserted={}",
                chunk.importJobId(),
                chunk.chunkIndex(),
                rowsInserted);
    }

    public static void logChunkFailure(BatchChunk chunk, Exception exception) {
        log.error(
                "batch.import.chunk.failure importJobId={} chunkIndex={} size={} error={}",
                chunk.importJobId(),
                chunk.chunkIndex(),
                chunk.size(),
                exception.getMessage(),
                exception);
    }

    public static void logJobComplete(BatchImportExecutionResult result) {
        log.info(
                "batch.import.job.complete importJobId={} totalOrders={} totalChunks={} "
                        + "successfulChunks={} failedChunks={} rowsInserted={} fullySuccessful={}",
                result.importJobId(),
                result.totalOrders(),
                result.totalChunks(),
                result.successfulChunks(),
                result.failedChunks(),
                result.rowsInserted(),
                result.isFullySuccessful());
    }

    public static void logJobRejected(UUID importJobId, String reason) {
        log.warn("batch.import.job.rejected importJobId={} reason={}", importJobId, reason);
    }
}
