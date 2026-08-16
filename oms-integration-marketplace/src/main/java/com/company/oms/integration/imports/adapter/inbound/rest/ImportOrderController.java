package com.company.oms.integration.imports.adapter.inbound.rest;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.company.oms.integration.imports.api.dto.BatchImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.BatchImportRequestDto;
import com.company.oms.integration.imports.api.dto.BatchImportStatusResponseDto;
import com.company.oms.integration.imports.api.dto.BulkImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.BulkImportRequestDto;
import com.company.oms.integration.imports.api.dto.BulkImportStatusResponseDto;
import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.api.dto.ImportStatusResponseDto;
import com.company.oms.integration.imports.application.BatchImportAcceptanceService;
import com.company.oms.integration.imports.application.BulkImportAcceptanceService;
import com.company.oms.integration.imports.application.ImportAcceptanceService;
import com.company.oms.integration.imports.application.ImportStatusQueryService;
import com.company.oms.integration.imports.application.support.SecurityContextHelper;
import com.company.oms.platform.observability.CorrelationIdFilter;
import com.company.oms.platform.web.ImportRequestValidationFilter;

@RestController
@RequestMapping("/api/v1/orders")
public class ImportOrderController {

    private final ImportAcceptanceService importAcceptanceService;
    private final BatchImportAcceptanceService batchImportAcceptanceService;
    private final BulkImportAcceptanceService bulkImportAcceptanceService;
    private final ImportStatusQueryService importStatusQueryService;

    public ImportOrderController(
            ImportAcceptanceService importAcceptanceService,
            BatchImportAcceptanceService batchImportAcceptanceService,
            BulkImportAcceptanceService bulkImportAcceptanceService,
            ImportStatusQueryService importStatusQueryService) {
        this.importAcceptanceService = importAcceptanceService;
        this.batchImportAcceptanceService = batchImportAcceptanceService;
        this.bulkImportAcceptanceService = bulkImportAcceptanceService;
        this.importStatusQueryService = importStatusQueryService;
    }

    @PostMapping("/import")
    public ResponseEntity<ImportAcceptedResponseDto> importOrder(
            @Valid @RequestBody ImportOrderRequestDto request,
            @RequestHeader(ImportRequestValidationFilter.IDEMPOTENCY_HEADER) String idempotencyKey,
            @RequestHeader(value = CorrelationIdFilter.HEADER, required = false) String correlationHeader,
            jakarta.servlet.http.HttpServletRequest httpRequest) {
        UUID correlationId = resolveCorrelationId(correlationHeader, httpRequest);
        var client = SecurityContextHelper.requireApiClient();
        ImportAcceptedResponseDto response = importAcceptanceService.acceptOrder(
                request, idempotencyKey, client, correlationId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @PostMapping("/import/batch")
    public ResponseEntity<BatchImportAcceptedResponseDto> importBatch(
            @Valid @RequestBody BatchImportRequestDto request,
            @RequestHeader(ImportRequestValidationFilter.IDEMPOTENCY_HEADER) String idempotencyKey,
            @RequestHeader(value = CorrelationIdFilter.HEADER, required = false) String correlationHeader,
            jakarta.servlet.http.HttpServletRequest httpRequest) {
        UUID correlationId = resolveCorrelationId(correlationHeader, httpRequest);
        var client = SecurityContextHelper.requireApiClient();
        BatchImportAcceptedResponseDto response = batchImportAcceptanceService.acceptBatch(
                request, idempotencyKey, client, correlationId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @PostMapping("/import/bulk")
    public ResponseEntity<BulkImportAcceptedResponseDto> importBulk(
            @Valid @RequestBody BulkImportRequestDto request,
            @RequestHeader(ImportRequestValidationFilter.IDEMPOTENCY_HEADER) String idempotencyKey,
            @RequestHeader(value = CorrelationIdFilter.HEADER, required = false) String correlationHeader,
            jakarta.servlet.http.HttpServletRequest httpRequest) {
        UUID correlationId = resolveCorrelationId(correlationHeader, httpRequest);
        var client = SecurityContextHelper.requireApiClient();
        BulkImportAcceptedResponseDto response = bulkImportAcceptanceService.acceptBulk(
                request, idempotencyKey, client, correlationId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/imports/{importId}")
    public ImportStatusResponseDto getImportStatus(@PathVariable UUID importId) {
        SecurityContextHelper.requireApiClient();
        return importStatusQueryService.getImportStatus(importId);
    }

    @GetMapping("/import/batch/{batchId}")
    public BatchImportStatusResponseDto getBatchStatus(@PathVariable UUID batchId) {
        SecurityContextHelper.requireApiClient();
        return importStatusQueryService.getBatchStatus(batchId);
    }

    @GetMapping("/import/bulk/{jobId}")
    public BulkImportStatusResponseDto getBulkStatus(@PathVariable UUID jobId) {
        SecurityContextHelper.requireApiClient();
        return bulkImportAcceptanceService.getStatus(jobId);
    }

    private static UUID resolveCorrelationId(String header, jakarta.servlet.http.HttpServletRequest request) {
        if (header != null && !header.isBlank()) {
            return UUID.fromString(header);
        }
        Object attribute = request.getAttribute(CorrelationIdFilter.MDC_KEY);
        if (attribute instanceof String value && !value.isBlank()) {
            return UUID.fromString(value);
        }
        return UUID.randomUUID();
    }
}
