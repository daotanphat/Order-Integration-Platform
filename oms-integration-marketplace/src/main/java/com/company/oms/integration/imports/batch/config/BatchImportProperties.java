package com.company.oms.integration.imports.batch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "oms.batch-import")
public record BatchImportProperties(
        int minJobSize,
        int maxJobSize,
        int minChunkSize,
        int maxChunkSize,
        int chunkSize,
        BatchFailureMode failureMode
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
    }
}
