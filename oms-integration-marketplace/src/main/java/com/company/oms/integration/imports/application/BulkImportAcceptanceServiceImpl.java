package com.company.oms.integration.imports.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.imports.api.dto.BulkImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.BulkImportRequestDto;
import com.company.oms.integration.imports.api.dto.BulkImportStatusResponseDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.batch.BulkImportAsyncRunner;
import com.company.oms.integration.imports.batch.config.BatchImportProperties;
import com.company.oms.integration.imports.batch.model.BatchImportJob;
import com.company.oms.integration.imports.batch.model.BatchImportOrderItem;
import com.company.oms.integration.imports.tracking.application.ImportJobTrackingService;
import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;
import com.company.oms.integration.imports.tracking.exception.ImportJobTrackingNotFoundException;
import com.company.oms.platform.security.ApiClientContext;
import com.company.oms.platform.security.ApiScopes;
import com.company.oms.shared.exception.BusinessException;
import com.company.oms.shared.exception.ErrorCode;

@Service
public class BulkImportAcceptanceServiceImpl implements BulkImportAcceptanceService {

    private final ImportJobTrackingService trackingService;
    private final BatchImportProperties batchImportProperties;
    private final BulkImportAsyncRunner asyncRunner;
    private final ObjectMapper objectMapper;

    public BulkImportAcceptanceServiceImpl(
            ImportJobTrackingService trackingService,
            BatchImportProperties batchImportProperties,
            BulkImportAsyncRunner asyncRunner,
            ObjectMapper objectMapper) {
        this.trackingService = trackingService;
        this.batchImportProperties = batchImportProperties;
        this.asyncRunner = asyncRunner;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public BulkImportAcceptedResponseDto acceptBulk(
            BulkImportRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId) {
        requireScope(client, ApiScopes.ORDERS_IMPORT_BULK);
        validateJobSize(request.orders().size());

        UUID jobId = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        Instant now = Instant.now();

        trackingService.createPending(jobId, batchId, correlationId, request.orders().size());
        List<BatchImportOrderItem> items = toItems(request.orders());
        BatchImportJob job = new BatchImportJob(jobId, items);
        trackingService.markQueued(jobId);

        asyncRunner.runAsync(job);

        MDC.put("bulkImportJobId", jobId.toString());
        return new BulkImportAcceptedResponseDto(
                jobId,
                "QUEUED",
                statusUrl(jobId),
                correlationId,
                request.orders().size(),
                now);
    }

    @Override
    @Transactional(readOnly = true)
    public BulkImportStatusResponseDto getStatus(UUID jobId) {
        ImportJobTracking tracking;
        try {
            tracking = trackingService.getRequired(jobId);
        } catch (ImportJobTrackingNotFoundException ex) {
            throw new BusinessException(
                    ErrorCode.IMPORT_NOT_FOUND,
                    HttpStatus.NOT_FOUND,
                    "Bulk import job not found: " + jobId);
        }
        return new BulkImportStatusResponseDto(
                tracking.id(),
                tracking.batchId(),
                tracking.status().name(),
                tracking.totalOrders(),
                tracking.processedOrders(),
                tracking.successfulOrders(),
                tracking.failedOrders(),
                tracking.errorCode(),
                tracking.errorMessage(),
                "/internal/batch-jobs/" + tracking.id() + "/failures/export.csv",
                tracking.createdAt(),
                tracking.startedAt(),
                tracking.completedAt());
    }

    private List<BatchImportOrderItem> toItems(List<ImportOrderRequestDto> orders) {
        List<BatchImportOrderItem> items = new ArrayList<>(orders.size());
        int rowNum = 0;
        for (ImportOrderRequestDto order : orders) {
            items.add(new BatchImportOrderItem(rowNum++, UUID.randomUUID(), serialize(order)));
        }
        return items;
    }

    private void validateJobSize(int size) {
        if (size < batchImportProperties.minJobSize() || size > batchImportProperties.maxJobSize()) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    HttpStatus.BAD_REQUEST,
                    "Bulk job size must be between "
                            + batchImportProperties.minJobSize()
                            + " and "
                            + batchImportProperties.maxJobSize()
                            + " (got "
                            + size
                            + ")");
        }
    }

    private String serialize(ImportOrderRequestDto request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize bulk order row", ex);
        }
    }

    private static String statusUrl(UUID jobId) {
        return "/api/v1/orders/import/bulk/" + jobId;
    }

    private static void requireScope(ApiClientContext client, String scope) {
        if (!client.hasScope(scope)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, HttpStatus.FORBIDDEN, "Missing required scope: " + scope);
        }
    }
}
