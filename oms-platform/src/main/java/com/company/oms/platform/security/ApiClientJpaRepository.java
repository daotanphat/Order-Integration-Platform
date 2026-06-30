package com.company.oms.platform.security;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ApiClientJpaRepository extends JpaRepository<ApiClientJpaEntity, java.util.UUID> {

    Optional<ApiClientJpaEntity> findByApiKeyHashAndActiveTrue(String apiKeyHash);
}
