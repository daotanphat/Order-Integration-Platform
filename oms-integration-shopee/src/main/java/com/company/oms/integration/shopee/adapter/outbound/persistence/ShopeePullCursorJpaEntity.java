package com.company.oms.integration.shopee.adapter.outbound.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(schema = "integration", name = "shopee_pull_cursor")
public class ShopeePullCursorJpaEntity {

    @Id
    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Column(name = "last_success_pull_to", nullable = false)
    private Instant lastSuccessPullTo;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShopeePullCursorJpaEntity() {
    }

    public ShopeePullCursorJpaEntity(Long shopId, Instant lastSuccessPullTo, Instant updatedAt) {
        this.shopId = shopId;
        this.lastSuccessPullTo = lastSuccessPullTo;
        this.updatedAt = updatedAt;
    }

    public Long getShopId() {
        return shopId;
    }

    public Instant getLastSuccessPullTo() {
        return lastSuccessPullTo;
    }

    public void setLastSuccessPullTo(Instant lastSuccessPullTo) {
        this.lastSuccessPullTo = lastSuccessPullTo;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
