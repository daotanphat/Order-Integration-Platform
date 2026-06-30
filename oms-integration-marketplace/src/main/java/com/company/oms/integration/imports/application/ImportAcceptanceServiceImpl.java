package com.company.oms.integration.imports.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.domain.repository.ImportJobRepository;
import com.company.oms.platform.security.ApiClientContext;
import com.company.oms.platform.security.ApiScopes;
import com.company.oms.shared.exception.BusinessException;
import com.company.oms.shared.exception.DuplicateImportException;
import com.company.oms.shared.exception.ErrorCode;

@Service
public class ImportAcceptanceServiceImpl implements ImportAcceptanceService {

    private final ImportJobService importJobService;
    private final ImportJobRepository importJobRepository;
    private final ImportMessagePublisher importMessagePublisher;
    private final ImportIdempotencyCache idempotencyCache;
    private final ObjectMapper objectMapper;

    public ImportAcceptanceServiceImpl(
            ImportJobService importJobService,
            ImportJobRepository importJobRepository,
            ImportMessagePublisher importMessagePublisher,
            ImportIdempotencyCache idempotencyCache,
            ObjectMapper objectMapper) {
        this.importJobService = importJobService;
        this.importJobRepository = importJobRepository;
        this.importMessagePublisher = importMessagePublisher;
        this.idempotencyCache = idempotencyCache;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public ImportAcceptedResponseDto acceptOrder(
            ImportOrderRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId) {
        requireScope(client, ApiScopes.ORDERS_IMPORT);

        Optional<ImportAcceptedResponseDto> cached = findCachedResponse(client.id(), idempotencyKey);
        if (cached.isPresent()) {
            return cached.get();
        }

        importJobRepository.findByApiClientIdAndIdempotencyKey(client.id(), idempotencyKey)
                .ifPresent(existing -> {
                    throw new DuplicateImportException(existing.id(), "Import already accepted for idempotency key");
                });

        String rawPayload = serialize(request);
        var job = importJobService.createAcceptedJob(request, idempotencyKey, client, correlationId, null, rawPayload);
        importMessagePublisher.publishImportOrder(job, request);

        ImportAcceptedResponseDto response = toResponse(job);
        idempotencyCache.putSingleImportResponse(client.id(), idempotencyKey, response);
        MDC.put("importId", job.id().toString());
        return response;
    }

    @Override
    public Optional<ImportAcceptedResponseDto> findCachedResponse(UUID apiClientId, String idempotencyKey) {
        return idempotencyCache.getSingleImportResponse(apiClientId, idempotencyKey)
                .or(() -> importJobRepository.findByApiClientIdAndIdempotencyKey(apiClientId, idempotencyKey)
                        .map(this::toResponse));
    }

    private ImportAcceptedResponseDto toResponse(com.company.oms.integration.imports.domain.model.ImportJob job) {
        return new ImportAcceptedResponseDto(
                job.id(),
                job.status().name(),
                statusUrl(job.id()),
                job.correlationId(),
                job.createdAt());
    }

    private String statusUrl(UUID importId) {
        return "/api/v1/orders/imports/" + importId;
    }

    private String serialize(ImportOrderRequestDto request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize import request", ex);
        }
    }

    private static void requireScope(ApiClientContext client, String scope) {
        if (!client.hasScope(scope)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Missing required scope: " + scope);
        }
    }
}
