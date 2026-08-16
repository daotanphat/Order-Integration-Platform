package com.company.oms.integration.imports.batch.failure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.oms.integration.imports.batch.failure.ChunkFailureCategory;
import com.company.oms.integration.imports.batch.failure.ChunkFailureStatus;

public interface BatchChunkFailureJpaRepository extends JpaRepository<BatchChunkFailureJpaEntity, UUID> {

    @Query("""
            select f from BatchChunkFailureJpaEntity f
            where f.status = com.company.oms.integration.imports.batch.failure.ChunkFailureStatus.PENDING_RETRY
              and f.nextRetryAt is not null
              and f.nextRetryAt <= :now
            order by f.nextRetryAt asc
            """)
    List<BatchChunkFailureJpaEntity> findDueRetries(@Param("now") Instant now);

    List<BatchChunkFailureJpaEntity> findByImportJobIdAndCategoryAndStatusIn(
            UUID importJobId,
            ChunkFailureCategory category,
            List<ChunkFailureStatus> statuses);
}
