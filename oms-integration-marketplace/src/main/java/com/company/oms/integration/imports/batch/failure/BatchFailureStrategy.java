package com.company.oms.integration.imports.batch.failure;

import com.company.oms.integration.imports.batch.model.BatchChunk;

/**
 * Defines how chunk-level failures affect the remainder of a bulk import job.
 */
public interface BatchFailureStrategy {

    void onChunkFailure(BatchChunk chunk, Exception exception);

    boolean shouldContinueAfterChunkFailure(BatchChunk chunk, Exception exception);
}
