package com.company.oms.integration.imports.tracking.application;

import com.company.oms.integration.imports.batch.model.BatchImportExecutionResult;
import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;

import java.util.UUID;

public interface ImportJobTrackingService {

    ImportJobTracking createPending(UUID importJobId, UUID batchId, UUID correlationId, int totalOrders);

    ImportJobTracking markQueued(UUID importJobId);

    ImportJobTracking markProcessing(UUID importJobId);

    ImportJobTracking completeFromExecution(UUID importJobId, BatchImportExecutionResult executionResult);

    ImportJobTracking markFailed(UUID importJobId, String errorCode, String errorMessage);

    ImportJobTracking scheduleRetry(UUID importJobId);

    ImportJobTracking getRequired(UUID importJobId);
}
