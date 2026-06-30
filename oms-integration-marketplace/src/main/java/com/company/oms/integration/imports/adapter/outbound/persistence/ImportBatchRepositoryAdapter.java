package com.company.oms.integration.imports.adapter.outbound.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.company.oms.integration.imports.domain.model.ImportBatch;
import com.company.oms.integration.imports.domain.model.ImportBatchStatus;
import com.company.oms.integration.imports.domain.repository.ImportBatchRepository;

@Repository
public class ImportBatchRepositoryAdapter implements ImportBatchRepository {

    private final ImportBatchJpaRepository jpaRepository;

    public ImportBatchRepositoryAdapter(ImportBatchJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public ImportBatch save(ImportBatch batch) {
        return toDomain(jpaRepository.save(toEntity(batch)));
    }

    @Override
    public Optional<ImportBatch> findById(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<ImportBatch> findByApiClientIdAndIdempotencyKey(UUID apiClientId, String idempotencyKey) {
        return jpaRepository.findByApiClientIdAndIdempotencyKey(apiClientId, idempotencyKey).map(this::toDomain);
    }

    private ImportBatchJpaEntity toEntity(ImportBatch batch) {
        ImportBatchJpaEntity entity = new ImportBatchJpaEntity();
        entity.setId(batch.id());
        entity.setApiClientId(batch.apiClientId());
        entity.setIdempotencyKey(batch.idempotencyKey());
        entity.setSource(batch.source());
        entity.setStatus(batch.status().name());
        entity.setTotalRows(batch.totalRows());
        entity.setAcceptedRows(batch.acceptedRows());
        entity.setCorrelationId(batch.correlationId());
        entity.setCreatedAt(batch.createdAt());
        entity.setCompletedAt(batch.completedAt());
        return entity;
    }

    private ImportBatch toDomain(ImportBatchJpaEntity entity) {
        return new ImportBatch(
                entity.getId(),
                entity.getApiClientId(),
                entity.getIdempotencyKey(),
                entity.getSource(),
                ImportBatchStatus.valueOf(entity.getStatus()),
                entity.getTotalRows(),
                entity.getAcceptedRows(),
                entity.getCorrelationId(),
                entity.getCreatedAt(),
                entity.getCompletedAt());
    }
}
