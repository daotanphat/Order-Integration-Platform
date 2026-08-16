package com.company.oms.integration.imports.batch.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "oms.batch-import")
public record BatchImportProperties(
        int minJobSize,
        int maxJobSize,
        int minChunkSize,
        int maxChunkSize,
        int chunkSize,
        BatchFailureMode failureMode,
        Integer retryMaxAttempts,
        Long retryDelay1Ms,
        Long retryDelay2Ms,
        Long retryDelay3Ms,
        Long retryPollIntervalMs
) {
    public BatchImportProperties {
        if (minJobSize < 1) {
            throw new IllegalArgumentException("minJobSize must be positive");
        }
        if (maxJobSize < minJobSize) {
            throw new IllegalArgumentException("maxJobSize must be >= minJobSize");
        }
        if (minChunkSize < 1) {
            throw new IllegalArgumentException("minChunkSize must be positive");
        }
        if (maxChunkSize < minChunkSize) {
            throw new IllegalArgumentException("maxChunkSize must be >= minChunkSize");
        }
        if (chunkSize < minChunkSize || chunkSize > maxChunkSize) {
            throw new IllegalArgumentException(
                    "chunkSize must be between minChunkSize and maxChunkSize inclusive");
        }
        if (retryMaxAttempts == null || retryMaxAttempts < 1) {
            retryMaxAttempts = 3;
        }
        if (retryDelay1Ms == null || retryDelay1Ms < 0) {
            retryDelay1Ms = 30_000L;
        }
        if (retryDelay2Ms == null || retryDelay2Ms < 0) {
            retryDelay2Ms = 120_000L;
        }
        if (retryDelay3Ms == null || retryDelay3Ms < 0) {
            retryDelay3Ms = 600_000L;
        }
        if (retryPollIntervalMs == null || retryPollIntervalMs < 1000) {
            retryPollIntervalMs = 5_000L;
        }
    }

    public Duration delayForAttempt(int attemptCount) {
        return switch (attemptCount) {
            case 0 -> Duration.ofMillis(retryDelay1Ms);
            case 1 -> Duration.ofMillis(retryDelay2Ms);
            default -> Duration.ofMillis(retryDelay3Ms);
        };
    }
}
