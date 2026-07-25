package com.company.oms.integration.shopee.application;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.shopee.adapter.outbound.http.ShopeeApiClient;
import com.company.oms.integration.shopee.adapter.outbound.persistence.ShopeePullCursorJpaEntity;
import com.company.oms.integration.shopee.adapter.outbound.persistence.ShopeePullCursorJpaRepository;
import com.company.oms.integration.shopee.config.ShopeeProperties;

@Service
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeePullReconciler {

    private static final Logger log = LoggerFactory.getLogger(ShopeePullReconciler.class);
    public static final String SOURCE = "PULL";

    private final ShopeeProperties properties;
    private final ShopeeApiClient apiClient;
    private final ShopeeIngestOrchestrator orchestrator;
    private final ShopeePullCursorJpaRepository cursorRepository;

    public ShopeePullReconciler(
            ShopeeProperties properties,
            ShopeeApiClient apiClient,
            ShopeeIngestOrchestrator orchestrator,
            ShopeePullCursorJpaRepository cursorRepository) {
        this.properties = properties;
        this.apiClient = apiClient;
        this.orchestrator = orchestrator;
        this.cursorRepository = cursorRepository;
    }

    @Transactional
    public void reconcile() {
        if (!properties.credentialsConfigured()) {
            log.warn("Shopee pull skipped: credentials not configured");
            return;
        }

        try {
            apiClient.ensureValidAccessToken();
        } catch (RuntimeException ex) {
            log.error("Shopee pull aborted: cannot obtain access_token", ex);
            return;
        }

        Instant now = Instant.now();
        Instant cursor = cursorRepository.findById(properties.shopId())
                .map(ShopeePullCursorJpaEntity::getLastSuccessPullTo)
                .orElse(now.minus(properties.initialLookbackHours(), ChronoUnit.HOURS));

        Instant timeFrom = cursor.minus(properties.overlapMinutes(), ChronoUnit.MINUTES);
        Instant timeTo = now;

        log.info(
                "Shopee pull starting shopId={} from={} to={}",
                properties.shopId(),
                timeFrom,
                timeTo);

        List<String> orderSns = apiClient.getOrderSns(timeFrom, timeTo);
        int accepted = 0;
        int duplicate = 0;
        int skipped = 0;
        int failed = 0;
        for (String orderSn : orderSns) {
            var result = orchestrator.ingestOrderSn(orderSn, SOURCE, null);
            switch (result.status()) {
                case ACCEPTED -> accepted++;
                case DUPLICATE -> duplicate++;
                case SKIPPED -> skipped++;
                case FAILED -> failed++;
            }
        }

        upsertCursor(properties.shopId(), timeTo);
        log.info(
                "Shopee pull finished shopId={} orders={} accepted={} duplicate={} skipped={} failed={}",
                properties.shopId(),
                orderSns.size(),
                accepted,
                duplicate,
                skipped,
                failed);
    }

    private void upsertCursor(long shopId, Instant pullTo) {
        ShopeePullCursorJpaEntity entity = cursorRepository.findById(shopId)
                .orElseGet(() -> new ShopeePullCursorJpaEntity(shopId, pullTo, Instant.now()));
        entity.setLastSuccessPullTo(pullTo);
        entity.setUpdatedAt(Instant.now());
        cursorRepository.save(entity);
    }
}
