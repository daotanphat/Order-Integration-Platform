package com.company.oms.platform.outbox;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(schema = "platform", name = "outbox")
public class OutboxJpaEntity {

    @Id
    private UUID id;

    @Column(name = "aggregate_type", nullable = false)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "correlation_id")
    private UUID correlationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "retry_count", nullable = false)
    private short retryCount;

    @Column(name = "last_error")
    private String lastError;

    public static OutboxJpaEntity from(OutboxEntry entry) {
        OutboxJpaEntity entity = new OutboxJpaEntity();
        entity.id = entry.id();
        entity.aggregateType = entry.aggregateType();
        entity.aggregateId = entry.aggregateId();
        entity.eventType = entry.eventType();
        entity.payload = entry.payloadJson();
        entity.correlationId = entry.correlationId();
        entity.createdAt = entry.createdAt();
        entity.sentAt = entry.sentAt();
        entity.retryCount = entry.retryCount();
        entity.lastError = entry.lastError();
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public UUID getCorrelationId() {
        return correlationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public short getRetryCount() {
        return retryCount;
    }

    public String getLastError() {
        return lastError;
    }

    public void setSentAt(Instant sentAt) {
        this.sentAt = sentAt;
    }

    public void setRetryCount(short retryCount) {
        this.retryCount = retryCount;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }
}
