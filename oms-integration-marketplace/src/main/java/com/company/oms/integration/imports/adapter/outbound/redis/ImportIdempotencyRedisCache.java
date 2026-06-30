package com.company.oms.integration.imports.adapter.outbound.redis;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;
import com.company.oms.integration.imports.application.ImportIdempotencyCache;

@Component
@ConditionalOnBean(StringRedisTemplate.class)
public class ImportIdempotencyRedisCache implements ImportIdempotencyCache {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    public ImportIdempotencyRedisCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${oms.import.idempotency-ttl-hours:72}") long ttlHours) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.ttl = Duration.ofHours(ttlHours);
    }

    @Override
    public Optional<ImportAcceptedResponseDto> getSingleImportResponse(UUID apiClientId, String idempotencyKey) {
        String json = redisTemplate.opsForValue().get(singleKey(apiClientId, idempotencyKey));
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, ImportAcceptedResponseDto.class));
        } catch (JsonProcessingException ex) {
            return Optional.empty();
        }
    }

    @Override
    public void putSingleImportResponse(UUID apiClientId, String idempotencyKey, ImportAcceptedResponseDto response) {
        try {
            redisTemplate.opsForValue().set(
                    singleKey(apiClientId, idempotencyKey),
                    objectMapper.writeValueAsString(response),
                    ttl);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to cache idempotent import response", ex);
        }
    }

    @Override
    public Optional<String> getBatchImportResponseJson(UUID apiClientId, String idempotencyKey) {
        return Optional.ofNullable(redisTemplate.opsForValue().get(batchKey(apiClientId, idempotencyKey)));
    }

    @Override
    public void putBatchImportResponseJson(UUID apiClientId, String idempotencyKey, String responseJson) {
        redisTemplate.opsForValue().set(batchKey(apiClientId, idempotencyKey), responseJson, ttl);
    }

    @Override
    public Duration ttl() {
        return ttl;
    }

    private static String singleKey(UUID apiClientId, String idempotencyKey) {
        return "idempotency:import:single:" + apiClientId + ":" + idempotencyKey;
    }

    private static String batchKey(UUID apiClientId, String idempotencyKey) {
        return "idempotency:import:batch:" + apiClientId + ":" + idempotencyKey;
    }
}
