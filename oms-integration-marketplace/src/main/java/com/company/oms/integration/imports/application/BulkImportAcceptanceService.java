package com.company.oms.integration.imports.application;

import java.util.UUID;

import com.company.oms.integration.imports.api.dto.BulkImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.BulkImportRequestDto;
import com.company.oms.integration.imports.api.dto.BulkImportStatusResponseDto;
import com.company.oms.platform.security.ApiClientContext;

public interface BulkImportAcceptanceService {

    BulkImportAcceptedResponseDto acceptBulk(
            BulkImportRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId);

    BulkImportStatusResponseDto getStatus(UUID jobId);
}
