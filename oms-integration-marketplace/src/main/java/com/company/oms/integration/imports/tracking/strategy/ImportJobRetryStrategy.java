package com.company.oms.integration.imports.tracking.strategy;

import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;

/**
 * Decides whether a failed import job may be retried.
 */
public interface ImportJobRetryStrategy {

    boolean canRetry(ImportJobTracking tracking);

    void validateRetry(ImportJobTracking tracking);
}
