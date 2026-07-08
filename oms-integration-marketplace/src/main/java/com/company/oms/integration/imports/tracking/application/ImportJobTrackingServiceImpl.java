package com.company.oms.integration.imports.tracking.application;

import java.time.Instant;
import java.util.UUID;

import com.company.oms.integration.imports.batch.model.BatchImportExecutionResult;
import com.company.oms.integration.imports.tracking.config.ImportJobTrackingProperties;
import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;
import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingRepository;
import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;
import com.company.oms.integration.imports.tracking.exception.ImportJobTrackingNotFoundException;
import com.company.oms.integration.imports.tracking.logging.ImportJobTrackingLogging;
import com.company.oms.integration.imports.tracking.strategy.ImportJobRetryStrategy;
import com.company.oms.integration.imports.tracking.strategy.ImportJobStatusUpdateStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportJobTrackingServiceImpl implements ImportJobTrackingService {

    private static final Logger log = LoggerFactory.getLogger(ImportJobTrackingServiceImpl.class);

    private final ImportJobTrackingRepository repository;
    private final ImportJobStatusUpdateStrategy statusUpdateStrategy;
    private final ImportJobRetryStrategy retryStrategy;
    private final ImportJobTrackingProperties properties;

    public ImportJobTrackingServiceImpl(
            ImportJobTrackingRepository repository,
            ImportJobStatusUpdateStrategy statusUpdateStrategy,
            ImportJobRetryStrategy retryStrategy,
            ImportJobTrackingProperties properties) {
        this.repository = repository;
        this.statusUpdateStrategy = statusUpdateStrategy;
        this.retryStrategy = retryStrategy;
        this.properties = properties;
    }

    @Override
    @Transactional
    public ImportJobTracking createPending(UUID importJobId, UUID batchId, UUID correlationId, int totalOrders) {
        Instant now = Instant.now();
        ImportJobTracking tracking = new ImportJobTracking(
                importJobId,
                batchId,
                correlationId,
                ImportJobTrackingStatus.PENDING,
                totalOrders,
                0,
                0,
                0,
                0,
                properties.defaultMaxRetries(),
                null,
                null,
                now,
                now,
                null,
                null,
                null);
        ImportJobTracking saved = repository.save(tracking);
        ImportJobTrackingLogging.logStatusChange(saved, null, ImportJobTrackingStatus.PENDING);
        return saved;
    }

    @Override
    @Transactional
    public ImportJobTracking markQueued(UUID importJobId) {
        ImportJobTracking current = getRequired(importJobId);
        statusUpdateStrategy.validateTransition(current.status(), ImportJobTrackingStatus.QUEUED);
        Instant now = Instant.now();
        ImportJobTracking updated = repository.save(current.withQueued(now));
        ImportJobTrackingLogging.logStatusChange(updated, current.status(), ImportJobTrackingStatus.QUEUED);
        return updated;
    }

    @Override
    @Transactional
    public ImportJobTracking markProcessing(UUID importJobId) {
        ImportJobTracking current = getRequired(importJobId);
        statusUpdateStrategy.validateTransition(current.status(), ImportJobTrackingStatus.PROCESSING);
        Instant now = Instant.now();
        ImportJobTracking updated = repository.save(current.withProcessing(now));
        ImportJobTrackingLogging.logStatusChange(updated, current.status(), ImportJobTrackingStatus.PROCESSING);
        return updated;
    }

    @Override
    @Transactional
    public ImportJobTracking completeFromExecution(UUID importJobId, BatchImportExecutionResult executionResult) {
        ImportJobTracking current = getRequired(importJobId);
        ImportJobTrackingStatus targetStatus = statusUpdateStrategy.resolveCompletionStatus(
                executionResult.successfulChunks(),
                executionResult.failedChunks(),
                executionResult.totalChunks());
        statusUpdateStrategy.validateTransition(current.status(), targetStatus);

        int processedOrders = executionResult.rowsInserted();
        int failedOrders = Math.max(0, executionResult.totalOrders() - processedOrders);
        String errorCode = targetStatus == ImportJobTrackingStatus.FAILED ? "BATCH_EXECUTION_FAILED" : null;
        String errorMessage = targetStatus == ImportJobTrackingStatus.FAILED
                ? "No orders were inserted during batch execution"
                : null;

        Instant now = Instant.now();
        ImportJobTracking updated = repository.save(current.withCompletion(
                targetStatus,
                processedOrders,
                processedOrders,
                failedOrders,
                errorCode,
                errorMessage,
                now));
        ImportJobTrackingLogging.logCompletion(updated, executionResult);
        log.info(
                "Import job tracking completed importJobId={} status={} processedOrders={} failedOrders={}",
                importJobId,
                targetStatus,
                processedOrders,
                failedOrders);
        return updated;
    }

    @Override
    @Transactional
    public ImportJobTracking markFailed(UUID importJobId, String errorCode, String errorMessage) {
        ImportJobTracking current = getRequired(importJobId);
        statusUpdateStrategy.validateTransition(current.status(), ImportJobTrackingStatus.FAILED);
        Instant now = Instant.now();
        ImportJobTracking updated = repository.save(current.withCompletion(
                ImportJobTrackingStatus.FAILED,
                current.processedOrders(),
                current.successfulOrders(),
                current.failedOrders(),
                errorCode,
                errorMessage,
                now));
        ImportJobTrackingLogging.logStatusChange(updated, current.status(), ImportJobTrackingStatus.FAILED);
        return updated;
    }

    @Override
    @Transactional
    public ImportJobTracking scheduleRetry(UUID importJobId) {
        ImportJobTracking current = getRequired(importJobId);
        retryStrategy.validateRetry(current);
        statusUpdateStrategy.validateTransition(current.status(), ImportJobTrackingStatus.QUEUED);
        Instant now = Instant.now();
        ImportJobTracking updated = repository.save(current.withRetry(now));
        ImportJobTrackingLogging.logRetryScheduled(updated);
        return updated;
    }

    @Override
    @Transactional(readOnly = true)
    public ImportJobTracking getRequired(UUID importJobId) {
        return repository.findById(importJobId)
                .orElseThrow(() -> new ImportJobTrackingNotFoundException(importJobId));
    }
}
