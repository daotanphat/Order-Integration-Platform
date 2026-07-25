package com.company.oms.integration.imports.application;

import java.util.UUID;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.platform.security.ApiClientContext;

public interface ImportJobService {

    ImportJob createAcceptedJob(
            ImportOrderRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId,
            UUID batchId,
            String rawPayloadJson);

    void markProcessing(UUID importJobId);

    void markCompleted(UUID importJobId);

    void markRejected(UUID importJobId, String errorCode, String errorMessage);

    void markFailed(UUID importJobId, String errorCode, String errorMessage);

    void markDuplicate(UUID importJobId);
}
