package com.company.oms.integration.imports.adapter.outbound.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.integration.imports.domain.model.ImportJobStatus;
import com.company.oms.integration.imports.domain.repository.ImportJobRepository;
import com.company.oms.shared.domain.Channel;

@Repository
public class ImportJobRepositoryAdapter implements ImportJobRepository {

    private final IntegrationMessageJpaRepository jpaRepository;

    public ImportJobRepositoryAdapter(IntegrationMessageJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public ImportJob save(ImportJob job) {
        IntegrationMessageJpaEntity entity = toEntity(job);
        IntegrationMessageJpaEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<ImportJob> findById(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<ImportJob> findByApiClientIdAndIdempotencyKey(UUID apiClientId, String idempotencyKey) {
        return jpaRepository.findByApiClientIdAndIdempotencyKey(apiClientId, idempotencyKey).map(this::toDomain);
    }

    @Override
    public void updateStatus(
            UUID id,
            ImportJobStatus status,
            String errorCode,
            String errorMessage,
            Instant processedAt) {
        IntegrationMessageJpaEntity entity = jpaRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Import job not found: " + id));
        entity.setStatus(status.name());
        entity.setErrorCode(errorCode);
        entity.setErrorMessage(errorMessage);
        entity.setProcessedAt(processedAt);
        entity.setUpdatedAt(Instant.now());
        jpaRepository.save(entity);
    }

    private IntegrationMessageJpaEntity toEntity(ImportJob job) {
        IntegrationMessageJpaEntity entity = new IntegrationMessageJpaEntity();
        entity.setId(job.id());
        entity.setBatchId(job.batchId());
        entity.setReceivedAt(job.createdAt());
        entity.setApiClientId(job.apiClientId());
        entity.setChannel(job.channel().name());
        entity.setMessageType("ORDER_IMPORT");
        entity.setIdempotencyKey(job.idempotencyKey());
        entity.setExternalReference(job.externalOrderId());
        entity.setRawPayload(job.rawPayloadJson());
        entity.setStatus(job.status().name());
        entity.setCorrelationId(job.correlationId());
        entity.setRetryCount((short) 0);
        entity.setCreatedAt(job.createdAt());
        entity.setUpdatedAt(job.updatedAt());
        return entity;
    }

    private ImportJob toDomain(IntegrationMessageJpaEntity entity) {
        return new ImportJob(
                entity.getId(),
                entity.getBatchId(),
                entity.getApiClientId(),
                Channel.valueOf(entity.getChannel()),
                entity.getIdempotencyKey(),
                entity.getExternalReference(),
                entity.getRawPayload(),
                ImportJobStatus.valueOf(entity.getStatus()),
                entity.getCorrelationId(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
