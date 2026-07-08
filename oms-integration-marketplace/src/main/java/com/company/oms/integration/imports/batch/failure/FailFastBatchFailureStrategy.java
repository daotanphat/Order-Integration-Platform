package com.company.oms.integration.imports.batch.failure;

import com.company.oms.integration.imports.batch.logging.BatchImportLogging;
import com.company.oms.integration.imports.batch.model.BatchChunk;

/**
 * Stops the bulk import on the first chunk failure.
 */
public class FailFastBatchFailureStrategy implements BatchFailureStrategy {

    @Override
    public void onChunkFailure(BatchChunk chunk, Exception exception) {
        BatchImportLogging.logChunkFailure(chunk, exception);
    }

    @Override
    public boolean shouldContinueAfterChunkFailure(BatchChunk chunk, Exception exception) {
        return false;
    }
}
