package com.company.oms.integration.imports.application;

import java.util.Optional;
import java.util.UUID;

import com.company.oms.integration.imports.api.dto.BatchImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.BatchImportRequestDto;
import com.company.oms.platform.security.ApiClientContext;

public interface BatchImportAcceptanceService {

    BatchImportAcceptedResponseDto acceptBatch(
            BatchImportRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId);

    Optional<BatchImportAcceptedResponseDto> findCachedResponse(
            UUID apiClientId,
            String idempotencyKey);
}
