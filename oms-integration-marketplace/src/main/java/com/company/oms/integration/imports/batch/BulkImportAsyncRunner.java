package com.company.oms.integration.imports.batch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.batch.model.BatchImportJob;
import com.company.oms.integration.imports.tracking.application.ImportJobTrackingService;

/**
 * Runs {@link BatchExecutor} off the HTTP thread after bulk accept returns 202.
 */
@Component
public class BulkImportAsyncRunner {

    private static final Logger log = LoggerFactory.getLogger(BulkImportAsyncRunner.class);

    private final BatchExecutor batchExecutor;
    private final ImportJobTrackingService trackingService;

    public BulkImportAsyncRunner(BatchExecutor batchExecutor, ImportJobTrackingService trackingService) {
        this.batchExecutor = batchExecutor;
        this.trackingService = trackingService;
    }

    @Async("bulkImportExecutor")
    public void runAsync(BatchImportJob job) {
        try {
            log.info("Starting async bulk JDBC import jobId={} orders={}", job.importJobId(), job.orders().size());
            batchExecutor.execute(job);
        } catch (RuntimeException ex) {
            log.error("Bulk JDBC import failed jobId={}", job.importJobId(), ex);
            try {
                trackingService.markFailed(job.importJobId(), "BULK_EXECUTION_ERROR", ex.getMessage());
            } catch (RuntimeException nested) {
                log.error("Failed to mark bulk job failed jobId={}", job.importJobId(), nested);
            }
        }
    }
}
