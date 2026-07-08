package com.company.oms.integration.imports.tracking.strategy;

import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;

/**
 * Validates and applies import-job status transitions.
 */
public interface ImportJobStatusUpdateStrategy {

    void validateTransition(ImportJobTrackingStatus current, ImportJobTrackingStatus target);

    boolean isTerminal(ImportJobTrackingStatus status);

    ImportJobTrackingStatus resolveCompletionStatus(int successfulChunks, int failedChunks, int totalChunks);
}
