package com.company.oms.integration.imports.application;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.integration.imports.domain.model.ImportJobStatus;
import com.company.oms.integration.imports.domain.repository.ImportJobRepository;
import com.company.oms.platform.security.ApiClientContext;

@Service
public class ImportJobServiceImpl implements ImportJobService {

    private final ImportJobRepository importJobRepository;

    public ImportJobServiceImpl(ImportJobRepository importJobRepository) {
        this.importJobRepository = importJobRepository;
    }

    @Override
    @Transactional
    public ImportJob createAcceptedJob(
            ImportOrderRequestDto request,
            String idempotencyKey,
            ApiClientContext client,
            UUID correlationId,
            UUID batchId,
            String rawPayloadJson) {
        Instant now = Instant.now();
        ImportJob job = new ImportJob(
                UUID.randomUUID(),
                batchId,
                client.id(),
                request.channel(),
                idempotencyKey,
                request.externalOrderId(),
                rawPayloadJson,
                ImportJobStatus.ACCEPTED,
                correlationId,
                now,
                now);
        return importJobRepository.save(job);
    }

    @Override
    @Transactional
    public void markProcessing(UUID importJobId) {
        importJobRepository.updateStatus(importJobId, ImportJobStatus.PROCESSING, null, null, null);
    }

    @Override
    @Transactional
    public void markCompleted(UUID importJobId) {
        importJobRepository.updateStatus(importJobId, ImportJobStatus.COMPLETED, null, null, Instant.now());
    }

    @Override
    @Transactional
    public void markRejected(UUID importJobId, String errorCode, String errorMessage) {
        importJobRepository.updateStatus(importJobId, ImportJobStatus.REJECTED, errorCode, errorMessage, Instant.now());
    }

    @Override
    @Transactional
    public void markFailed(UUID importJobId, String errorCode, String errorMessage) {
        importJobRepository.updateStatus(importJobId, ImportJobStatus.FAILED, errorCode, errorMessage, Instant.now());
    }

    @Override
    @Transactional
    public void markDuplicate(UUID importJobId) {
        importJobRepository.updateStatus(
                importJobId,
                ImportJobStatus.DUPLICATE,
                "DUPLICATE_ORDER",
                "Order already exists",
                Instant.now());
    }
}
