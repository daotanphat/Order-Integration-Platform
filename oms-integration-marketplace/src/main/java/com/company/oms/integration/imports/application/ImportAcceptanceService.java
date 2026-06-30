package com.company.oms.integration.imports.application;

import java.util.Optional;
import java.util.UUID;

import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.platform.security.ApiClientContext;

public interface ImportAcceptanceService {

    ImportAcceptedResponseDto acceptOrder(
            ImportOrderRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId);

    Optional<ImportAcceptedResponseDto> findCachedResponse(
            UUID apiClientId,
            String idempotencyKey);
}
