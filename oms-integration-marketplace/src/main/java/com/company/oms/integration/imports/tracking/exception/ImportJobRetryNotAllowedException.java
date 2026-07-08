package com.company.oms.integration.imports.tracking.exception;

import java.util.UUID;

public class ImportJobRetryNotAllowedException extends RuntimeException {

    private final UUID importJobId;
    private final int retryCount;
    private final int maxRetries;

    public ImportJobRetryNotAllowedException(UUID importJobId, int retryCount, int maxRetries) {
        super("Retry not allowed for import job " + importJobId + " (retryCount=" + retryCount + ", maxRetries=" + maxRetries + ")");
        this.importJobId = importJobId;
        this.retryCount = retryCount;
        this.maxRetries = maxRetries;
    }

    public UUID getImportJobId() {
        return importJobId;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public int getMaxRetries() {
        return maxRetries;
    }
}
