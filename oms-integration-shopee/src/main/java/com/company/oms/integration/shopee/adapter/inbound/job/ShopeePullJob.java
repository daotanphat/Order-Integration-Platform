package com.company.oms.integration.shopee.adapter.inbound.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.company.oms.integration.shopee.application.ShopeePullReconciler;

@Component
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeePullJob {

    private static final Logger log = LoggerFactory.getLogger(ShopeePullJob.class);

    private final ShopeePullReconciler reconciler;

    public ShopeePullJob(ShopeePullReconciler reconciler) {
        this.reconciler = reconciler;
    }

    @Scheduled(fixedDelayString = "${oms.shopee.poll-interval-ms:600000}")
    public void run() {
        try {
            reconciler.reconcile();
        } catch (RuntimeException ex) {
            log.error("Shopee scheduled pull failed", ex);
        }
    }
}
