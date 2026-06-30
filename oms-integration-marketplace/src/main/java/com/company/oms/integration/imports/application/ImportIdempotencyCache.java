package com.company.oms.integration.imports.application;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;

public interface ImportIdempotencyCache {

    Optional<ImportAcceptedResponseDto> getSingleImportResponse(UUID apiClientId, String idempotencyKey);

    void putSingleImportResponse(UUID apiClientId, String idempotencyKey, ImportAcceptedResponseDto response);

    Optional<String> getBatchImportResponseJson(UUID apiClientId, String idempotencyKey);

    void putBatchImportResponseJson(UUID apiClientId, String idempotencyKey, String responseJson);

    Duration ttl();
}
