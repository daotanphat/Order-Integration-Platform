package com.company.oms.integration.shopee.adapter.outbound.http;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.company.oms.integration.shopee.adapter.outbound.persistence.ShopeeShopTokenJpaEntity;
import com.company.oms.integration.shopee.adapter.outbound.persistence.ShopeeShopTokenJpaRepository;
import com.company.oms.integration.shopee.config.ShopeeProperties;

/**
 * Shopee tokens: DB is source of truth; in-memory cache for hot path.
 * Env/config seeds DB only when no row exists for the shop.
 */
@Component
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeeTokenStore {

    private static final Logger log = LoggerFactory.getLogger(ShopeeTokenStore.class);

    private final ShopeeProperties properties;
    private final ShopeeShopTokenJpaRepository repository;
    private final TransactionTemplate transactionTemplate;
    private final AtomicReference<Snapshot> snapshot = new AtomicReference<>(Snapshot.empty());

    public ShopeeTokenStore(
            ShopeeProperties properties,
            ShopeeShopTokenJpaRepository repository,
            PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.repository = repository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @PostConstruct
    void loadOrSeed() {
        transactionTemplate.executeWithoutResult(status -> {
            long shopId = properties.shopId();
            if (shopId <= 0) {
                log.warn("Shopee token store not seeded: shopId is not configured");
                return;
            }

            ShopeeShopTokenJpaEntity existing = repository.findById(shopId).orElse(null);
            if (existing != null) {
                snapshot.set(toSnapshot(existing));
                log.info(
                        "Loaded Shopee tokens from DB shopId={} expiresAt={}",
                        shopId,
                        existing.getExpiresAt());
                return;
            }

            String access = nullToEmpty(properties.accessToken());
            String refresh = nullToEmpty(properties.refreshToken());
            if (access.isBlank() && refresh.isBlank()) {
                log.warn("No Shopee tokens in DB or env for shopId={}", shopId);
                return;
            }

            Instant now = Instant.now();
            ShopeeShopTokenJpaEntity seeded = new ShopeeShopTokenJpaEntity(
                    shopId, access, refresh, null, now);
            repository.save(seeded);
            snapshot.set(toSnapshot(seeded));
            log.info("Seeded Shopee tokens from env into DB shopId={}", shopId);
        });
    }

    public String accessToken() {
        return snapshot.get().accessToken();
    }

    public String refreshToken() {
        return snapshot.get().refreshToken();
    }

    public boolean hasAccessToken() {
        return !accessToken().isBlank();
    }

    public boolean hasRefreshToken() {
        return !refreshToken().isBlank();
    }

    public boolean isAccessTokenExpiredOrNearExpiry(Instant now, long skewSeconds) {
        Instant expiresAt = snapshot.get().expiresAt();
        if (expiresAt == null || expiresAt.equals(Instant.EPOCH)) {
            return !hasAccessToken();
        }
        return !now.isBefore(expiresAt.minusSeconds(Math.max(0, skewSeconds)));
    }

    /**
     * Persist refreshed tokens in a new transaction so outer pull/webhook failures
     * do not roll back the new credentials.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void update(String accessToken, String refreshToken, Instant expiresAt) {
        long shopId = properties.shopId();
        String nextAccess = blankToFallback(accessToken, accessToken());
        String nextRefresh = blankToFallback(refreshToken, refreshToken());
        Instant nextExpiry = expiresAt != null ? expiresAt : snapshot.get().expiresAt();
        Instant now = Instant.now();

        ShopeeShopTokenJpaEntity entity = repository.findById(shopId)
                .orElseGet(() -> new ShopeeShopTokenJpaEntity(shopId, nextAccess, nextRefresh, nextExpiry, now));
        entity.setAccessToken(nextAccess);
        entity.setRefreshToken(nextRefresh);
        entity.setExpiresAt(nextExpiry);
        entity.setUpdatedAt(now);
        repository.saveAndFlush(entity);

        snapshot.set(new Snapshot(nextAccess, nextRefresh, nextExpiry == null ? Instant.EPOCH : nextExpiry));
        log.info("Persisted Shopee tokens to DB shopId={} expiresAt={}", shopId, nextExpiry);
    }

    private static Snapshot toSnapshot(ShopeeShopTokenJpaEntity entity) {
        Instant expires = entity.getExpiresAt() == null ? Instant.EPOCH : entity.getExpiresAt();
        return new Snapshot(
                nullToEmpty(entity.getAccessToken()),
                nullToEmpty(entity.getRefreshToken()),
                expires);
    }

    private static String blankToFallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record Snapshot(String accessToken, String refreshToken, Instant expiresAt) {
        static Snapshot empty() {
            return new Snapshot("", "", Instant.EPOCH);
        }
    }
}
