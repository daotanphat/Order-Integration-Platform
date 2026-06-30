package com.company.oms.platform.security;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(schema = "platform", name = "api_client")
public class ApiClientJpaEntity {

    @Id
    private UUID id;

    @Column(name = "client_name", nullable = false)
    private String clientName;

    @Column(name = "api_key_hash", nullable = false)
    private String apiKeyHash;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "varchar(256)[]", nullable = false)
    private String[] scopes;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(nullable = false)
    private int version;

    public UUID getId() {
        return id;
    }

    public String getClientName() {
        return clientName;
    }

    public String getApiKeyHash() {
        return apiKeyHash;
    }

    public List<String> getScopes() {
        return Arrays.asList(scopes);
    }

    public boolean isActive() {
        return active;
    }
}
