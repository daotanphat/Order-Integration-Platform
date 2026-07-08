package com.company.oms.integration.imports.tracking.adapter.outbound.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;
import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingRepository;
import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;

@Repository
public class ImportJobTrackingRepositoryAdapter implements ImportJobTrackingRepository {

    private final ImportJobTrackingJpaRepository jpaRepository;

    public ImportJobTrackingRepositoryAdapter(ImportJobTrackingJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public ImportJobTracking save(ImportJobTracking tracking) {
        return toDomain(jpaRepository.save(toEntity(tracking)));
    }

    @Override
    public Optional<ImportJobTracking> findById(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<ImportJobTracking> findByBatchId(UUID batchId) {
        return jpaRepository.findByBatchId(batchId).map(this::toDomain);
    }

    private ImportJobTrackingJpaEntity toEntity(ImportJobTracking tracking) {
        ImportJobTrackingJpaEntity entity = new ImportJobTrackingJpaEntity();
        entity.setId(tracking.id());
        entity.setBatchId(tracking.batchId());
        entity.setCorrelationId(tracking.correlationId());
        entity.setStatus(tracking.status().name());
        entity.setTotalOrders(tracking.totalOrders());
        entity.setProcessedOrders(tracking.processedOrders());
        entity.setSuccessfulOrders(tracking.successfulOrders());
        entity.setFailedOrders(tracking.failedOrders());
        entity.setRetryCount((short) tracking.retryCount());
        entity.setMaxRetries((short) tracking.maxRetries());
        entity.setErrorCode(tracking.errorCode());
        entity.setErrorMessage(tracking.errorMessage());
        entity.setCreatedAt(tracking.createdAt());
        entity.setUpdatedAt(tracking.updatedAt());
        entity.setQueuedAt(tracking.queuedAt());
        entity.setStartedAt(tracking.startedAt());
        entity.setCompletedAt(tracking.completedAt());
        return entity;
    }

    private ImportJobTracking toDomain(ImportJobTrackingJpaEntity entity) {
        return new ImportJobTracking(
                entity.getId(),
                entity.getBatchId(),
                entity.getCorrelationId(),
                ImportJobTrackingStatus.valueOf(entity.getStatus()),
                entity.getTotalOrders(),
                entity.getProcessedOrders(),
                entity.getSuccessfulOrders(),
                entity.getFailedOrders(),
                entity.getRetryCount(),
                entity.getMaxRetries(),
                entity.getErrorCode(),
                entity.getErrorMessage(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getQueuedAt(),
                entity.getStartedAt(),
                entity.getCompletedAt());
    }
}
