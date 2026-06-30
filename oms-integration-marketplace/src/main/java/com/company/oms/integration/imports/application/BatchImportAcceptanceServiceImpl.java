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

import com.company.oms.integration.imports.api.dto.BatchImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.BatchImportRequestDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.domain.model.ImportBatch;
import com.company.oms.integration.imports.domain.model.ImportBatchStatus;
import com.company.oms.integration.imports.domain.repository.ImportBatchRepository;
import com.company.oms.integration.imports.domain.repository.ImportJobRepository;
import com.company.oms.platform.security.ApiClientContext;
import com.company.oms.platform.security.ApiScopes;
import com.company.oms.shared.exception.BusinessException;
import com.company.oms.shared.exception.DuplicateImportException;
import com.company.oms.shared.exception.ErrorCode;

@Service
public class BatchImportAcceptanceServiceImpl implements BatchImportAcceptanceService {

    private final ImportBatchRepository importBatchRepository;
    private final ImportJobService importJobService;
    private final ImportJobRepository importJobRepository;
    private final ImportMessagePublisher importMessagePublisher;
    private final ImportIdempotencyCache idempotencyCache;
    private final ObjectMapper objectMapper;

    public BatchImportAcceptanceServiceImpl(
            ImportBatchRepository importBatchRepository,
            ImportJobService importJobService,
            ImportJobRepository importJobRepository,
            ImportMessagePublisher importMessagePublisher,
            ImportIdempotencyCache idempotencyCache,
            ObjectMapper objectMapper) {
        this.importBatchRepository = importBatchRepository;
        this.importJobService = importJobService;
        this.importJobRepository = importJobRepository;
        this.importMessagePublisher = importMessagePublisher;
        this.idempotencyCache = idempotencyCache;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public BatchImportAcceptedResponseDto acceptBatch(
            BatchImportRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId) {
        requireScope(client, ApiScopes.ORDERS_IMPORT_BATCH);

        Optional<BatchImportAcceptedResponseDto> cached = findCachedResponse(client.id(), idempotencyKey);
        if (cached.isPresent()) {
            return cached.get();
        }

        importBatchRepository.findByApiClientIdAndIdempotencyKey(client.id(), idempotencyKey)
                .ifPresent(existing -> {
                    throw new DuplicateImportException(existing.id(), "Batch import already accepted");
                });

        Instant now = Instant.now();
        UUID batchId = UUID.randomUUID();
        ImportBatch batch = new ImportBatch(
                batchId,
                client.id(),
                idempotencyKey,
                "REST_API",
                ImportBatchStatus.ACCEPTED,
                request.orders().size(),
                request.orders().size(),
                correlationId,
                now,
                null);
        importBatchRepository.save(batch);

        for (ImportOrderRequestDto order : request.orders()) {
            String orderIdempotencyKey = idempotencyKey + ":" + order.externalOrderId();
            importJobRepository.findByApiClientIdAndIdempotencyKey(client.id(), orderIdempotencyKey)
                    .ifPresent(existing -> {
                        throw new DuplicateImportException(
                                existing.id(),
                                "Duplicate externalOrderId in batch: " + order.externalOrderId());
                    });
            String rawPayload = serialize(order);
            var job = importJobService.createAcceptedJob(
                    order, orderIdempotencyKey, client, correlationId, batchId, rawPayload);
            importMessagePublisher.publishImportOrder(job, order);
        }

        BatchImportAcceptedResponseDto response = new BatchImportAcceptedResponseDto(
                batchId,
                ImportBatchStatus.ACCEPTED.name(),
                batchStatusUrl(batchId),
                correlationId,
                request.orders().size(),
                now);

        cacheBatchResponse(client.id(), idempotencyKey, response);
        MDC.put("batchId", batchId.toString());
        return response;
    }

    @Override
    public Optional<BatchImportAcceptedResponseDto> findCachedResponse(UUID apiClientId, String idempotencyKey) {
        return idempotencyCache.getBatchImportResponseJson(apiClientId, idempotencyKey)
                .flatMap(this::deserializeBatchResponse)
                .or(() -> importBatchRepository.findByApiClientIdAndIdempotencyKey(apiClientId, idempotencyKey)
                        .map(batch -> new BatchImportAcceptedResponseDto(
                                batch.id(),
                                batch.status().name(),
                                batchStatusUrl(batch.id()),
                                batch.correlationId(),
                                batch.totalRows(),
                                batch.createdAt())));
    }

    private void cacheBatchResponse(UUID apiClientId, String idempotencyKey, BatchImportAcceptedResponseDto response) {
        try {
            idempotencyCache.putBatchImportResponseJson(
                    apiClientId, idempotencyKey, objectMapper.writeValueAsString(response));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to cache batch import response", ex);
        }
    }

    private Optional<BatchImportAcceptedResponseDto> deserializeBatchResponse(String json) {
        try {
            return Optional.of(objectMapper.readValue(json, BatchImportAcceptedResponseDto.class));
        } catch (JsonProcessingException ex) {
            return Optional.empty();
        }
    }

    private String serialize(ImportOrderRequestDto request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize import order", ex);
        }
    }

    private static String batchStatusUrl(UUID batchId) {
        return "/api/v1/orders/import/batch/" + batchId;
    }

    private static void requireScope(ApiClientContext client, String scope) {
        if (!client.hasScope(scope)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Missing required scope: " + scope);
        }
    }
}
