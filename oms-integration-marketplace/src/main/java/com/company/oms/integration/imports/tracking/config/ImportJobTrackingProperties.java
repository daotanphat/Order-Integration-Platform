package com.company.oms.integration.imports.tracking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "oms.import-job-tracking")
public record ImportJobTrackingProperties(int defaultMaxRetries) {
    public ImportJobTrackingProperties {
        if (defaultMaxRetries < 0) {
            throw new IllegalArgumentException("defaultMaxRetries must be non-negative");
        }
    }
}
