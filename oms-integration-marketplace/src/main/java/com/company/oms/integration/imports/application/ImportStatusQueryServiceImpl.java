package com.company.oms.integration.imports.application;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.imports.api.dto.BatchImportStatusResponseDto;
import com.company.oms.integration.imports.api.dto.ImportStatusResponseDto;
import com.company.oms.integration.imports.domain.repository.ImportBatchRepository;
import com.company.oms.integration.imports.domain.repository.ImportJobRepository;
import com.company.oms.shared.exception.BusinessException;
import com.company.oms.shared.exception.ErrorCode;

@Service
@Transactional(readOnly = true)
public class ImportStatusQueryServiceImpl implements ImportStatusQueryService {

    private final ImportJobRepository importJobRepository;
    private final ImportBatchRepository importBatchRepository;

    public ImportStatusQueryServiceImpl(
            ImportJobRepository importJobRepository,
            ImportBatchRepository importBatchRepository) {
        this.importJobRepository = importJobRepository;
        this.importBatchRepository = importBatchRepository;
    }

    @Override
    public ImportStatusResponseDto getImportStatus(UUID importId) {
        return importJobRepository.findById(importId)
                .map(job -> new ImportStatusResponseDto(
                        job.id(),
                        job.status().name(),
                        job.batchId(),
                        job.channel().name(),
                        job.externalOrderId(),
                        job.correlationId(),
                        job.createdAt(),
                        null,
                        null,
                        null))
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.IMPORT_NOT_FOUND,
                        HttpStatus.NOT_FOUND,
                        "Import job not found: " + importId));
    }

    @Override
    public BatchImportStatusResponseDto getBatchStatus(UUID batchId) {
        return importBatchRepository.findById(batchId)
                .map(batch -> new BatchImportStatusResponseDto(
                        batch.id(),
                        batch.status().name(),
                        batch.totalRows(),
                        batch.acceptedRows(),
                        batch.correlationId(),
                        batch.createdAt(),
                        batch.completedAt()))
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.BATCH_NOT_FOUND,
                        HttpStatus.NOT_FOUND,
                        "Import batch not found: " + batchId));
    }
}
