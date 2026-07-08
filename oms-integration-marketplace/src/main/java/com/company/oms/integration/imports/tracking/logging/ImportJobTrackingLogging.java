package com.company.oms.integration.imports.tracking.logging;

import com.company.oms.integration.imports.batch.model.BatchImportExecutionResult;
import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;
import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ImportJobTrackingLogging {

    private static final Logger log = LoggerFactory.getLogger(ImportJobTrackingLogging.class);

    private ImportJobTrackingLogging() {
    }

    public static void logStatusChange(
            ImportJobTracking tracking,
            ImportJobTrackingStatus previousStatus,
            ImportJobTrackingStatus newStatus) {
        log.info(
                "import.job.tracking.status importJobId={} batchId={} from={} to={} retryCount={}",
                tracking.id(),
                tracking.batchId(),
                previousStatus,
                newStatus,
                tracking.retryCount());
    }

    public static void logCompletion(ImportJobTracking tracking, BatchImportExecutionResult executionResult) {
        log.info(
                "import.job.tracking.complete importJobId={} status={} totalOrders={} rowsInserted={} "
                        + "successfulChunks={} failedChunks={} retryCount={}",
                tracking.id(),
                tracking.status(),
                executionResult.totalOrders(),
                executionResult.rowsInserted(),
                executionResult.successfulChunks(),
                executionResult.failedChunks(),
                tracking.retryCount());
    }

    public static void logRetryScheduled(ImportJobTracking tracking) {
        log.warn(
                "import.job.tracking.retry importJobId={} retryCount={} maxRetries={} status={}",
                tracking.id(),
                tracking.retryCount(),
                tracking.maxRetries(),
                tracking.status());
    }
}
