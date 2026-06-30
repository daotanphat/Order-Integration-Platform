package com.company.oms.integration.imports.application;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.adapter.outbound.redis.ImportIdempotencyRedisCache;
import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;

@Component
@ConditionalOnMissingBean(ImportIdempotencyRedisCache.class)
public class NoOpImportIdempotencyCache implements ImportIdempotencyCache {

    @Override
    public Optional<ImportAcceptedResponseDto> getSingleImportResponse(UUID apiClientId, String idempotencyKey) {
        return Optional.empty();
    }

    @Override
    public void putSingleImportResponse(UUID apiClientId, String idempotencyKey, ImportAcceptedResponseDto response) {
    }

    @Override
    public Optional<String> getBatchImportResponseJson(UUID apiClientId, String idempotencyKey) {
        return Optional.empty();
    }

    @Override
    public void putBatchImportResponseJson(UUID apiClientId, String idempotencyKey, String responseJson) {
    }

    @Override
    public Duration ttl() {
        return Duration.ZERO;
    }
}
