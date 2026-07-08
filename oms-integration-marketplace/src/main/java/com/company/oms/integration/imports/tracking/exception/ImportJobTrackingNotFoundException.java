package com.company.oms.integration.imports.tracking.exception;

import java.util.UUID;

public class ImportJobTrackingNotFoundException extends RuntimeException {

    private final UUID importJobId;

    public ImportJobTrackingNotFoundException(UUID importJobId) {
        super("Import job tracking record not found: " + importJobId);
        this.importJobId = importJobId;
    }

    public UUID getImportJobId() {
        return importJobId;
    }
}
