package com.company.oms.order.adapter.outbound.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderJpaRepository extends JpaRepository<OrderJpaEntity, UUID> {

    boolean existsByOrderKey(String orderKey);

    Optional<OrderJpaEntity> findByOrderKey(String orderKey);
}
