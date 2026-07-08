package com.company.oms.integration.imports.tracking.exception;

import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;

public class InvalidImportJobStatusTransitionException extends RuntimeException {

    private final ImportJobTrackingStatus currentStatus;
    private final ImportJobTrackingStatus targetStatus;

    public InvalidImportJobStatusTransitionException(
            ImportJobTrackingStatus currentStatus,
            ImportJobTrackingStatus targetStatus) {
        super("Invalid import job status transition: " + currentStatus + " -> " + targetStatus);
        this.currentStatus = currentStatus;
        this.targetStatus = targetStatus;
    }

    public ImportJobTrackingStatus getCurrentStatus() {
        return currentStatus;
    }

    public ImportJobTrackingStatus getTargetStatus() {
        return targetStatus;
    }
}
