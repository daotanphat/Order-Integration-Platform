package com.company.oms.integration.imports.batch.failure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ChunkFailureRetryWorker {

    private static final Logger log = LoggerFactory.getLogger(ChunkFailureRetryWorker.class);

    private final ChunkFailureRetryService retryService;

    public ChunkFailureRetryWorker(ChunkFailureRetryService retryService) {
        this.retryService = retryService;
    }

    @Scheduled(fixedDelayString = "${oms.batch-import.retry-poll-interval-ms:5000}")
    public void poll() {
        try {
            retryService.processDueRetries();
        } catch (RuntimeException ex) {
            log.error("Chunk failure retry poll failed", ex);
        }
    }
}
