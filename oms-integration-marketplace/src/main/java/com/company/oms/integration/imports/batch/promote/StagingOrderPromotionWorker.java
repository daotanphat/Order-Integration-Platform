package com.company.oms.integration.imports.batch.promote;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.batch.persistence.StagingImportRow;
import com.company.oms.integration.imports.batch.persistence.StagingImportRowRepository;

/**
 * Polls staged bulk rows and promotes them to OMS orders.
 */
@Component
public class StagingOrderPromotionWorker {

    private static final Logger log = LoggerFactory.getLogger(StagingOrderPromotionWorker.class);
    private static final int BATCH_SIZE = 100;

    private final StagingImportRowRepository stagingRepository;
    private final StagingOrderPromotionService promotionService;

    public StagingOrderPromotionWorker(
            StagingImportRowRepository stagingRepository,
            StagingOrderPromotionService promotionService) {
        this.stagingRepository = stagingRepository;
        this.promotionService = promotionService;
    }

    @Scheduled(fixedDelayString = "${oms.batch-import.promote-poll-interval-ms:3000}")
    public void promoteStagedRows() {
        List<StagingImportRow> rows = stagingRepository.findStaged(BATCH_SIZE);
        if (rows.isEmpty()) {
            return;
        }
        log.debug("Promoting {} staged bulk import rows", rows.size());
        for (StagingImportRow row : rows) {
            promotionService.promote(row);
        }
    }
}
