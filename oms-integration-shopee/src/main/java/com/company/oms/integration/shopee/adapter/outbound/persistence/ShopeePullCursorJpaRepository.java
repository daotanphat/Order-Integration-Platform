package com.company.oms.integration.shopee.adapter.outbound.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ShopeePullCursorJpaRepository extends JpaRepository<ShopeePullCursorJpaEntity, Long> {
}
