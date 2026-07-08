package com.company.oms.integration.imports.tracking.domain;

import java.time.Instant;
import java.util.UUID;

public record ImportJobTracking(
        UUID id,
        UUID batchId,
        UUID correlationId,
        ImportJobTrackingStatus status,
        int totalOrders,
        int processedOrders,
        int successfulOrders,
        int failedOrders,
        int retryCount,
        int maxRetries,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant queuedAt,
        Instant startedAt,
        Instant completedAt
) {
    public ImportJobTracking withStatus(ImportJobTrackingStatus newStatus, Instant now) {
        return new ImportJobTracking(
                id,
                batchId,
                correlationId,
                newStatus,
                totalOrders,
                processedOrders,
                successfulOrders,
                failedOrders,
                retryCount,
                maxRetries,
                errorCode,
                errorMessage,
                createdAt,
                now,
                queuedAt,
                startedAt,
                completedAt);
    }

    public ImportJobTracking withQueued(Instant now) {
        return new ImportJobTracking(
                id,
                batchId,
                correlationId,
                ImportJobTrackingStatus.QUEUED,
                totalOrders,
                processedOrders,
                successfulOrders,
                failedOrders,
                retryCount,
                maxRetries,
                errorCode,
                errorMessage,
                createdAt,
                now,
                now,
                startedAt,
                completedAt);
    }

    public ImportJobTracking withProcessing(Instant now) {
        return new ImportJobTracking(
                id,
                batchId,
                correlationId,
                ImportJobTrackingStatus.PROCESSING,
                totalOrders,
                processedOrders,
                successfulOrders,
                failedOrders,
                retryCount,
                maxRetries,
                errorCode,
                errorMessage,
                createdAt,
                now,
                queuedAt,
                now,
                completedAt);
    }

    public ImportJobTracking withCompletion(
            ImportJobTrackingStatus terminalStatus,
            int processedOrders,
            int successfulOrders,
            int failedOrders,
            String errorCode,
            String errorMessage,
            Instant now) {
        return new ImportJobTracking(
                id,
                batchId,
                correlationId,
                terminalStatus,
                totalOrders,
                processedOrders,
                successfulOrders,
                failedOrders,
                retryCount,
                maxRetries,
                errorCode,
                errorMessage,
                createdAt,
                now,
                queuedAt,
                startedAt,
                now);
    }

    public ImportJobTracking withRetry(Instant now) {
        return new ImportJobTracking(
                id,
                batchId,
                correlationId,
                ImportJobTrackingStatus.QUEUED,
                totalOrders,
                0,
                0,
                0,
                retryCount + 1,
                maxRetries,
                null,
                null,
                createdAt,
                now,
                now,
                null,
                null);
    }
}
