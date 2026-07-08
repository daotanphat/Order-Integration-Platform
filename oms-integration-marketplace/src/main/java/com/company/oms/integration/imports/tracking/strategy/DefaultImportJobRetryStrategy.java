package com.company.oms.integration.imports.tracking.strategy;

import com.company.oms.integration.imports.tracking.config.ImportJobTrackingProperties;
import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;
import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;
import com.company.oms.integration.imports.tracking.exception.ImportJobRetryNotAllowedException;
import org.springframework.stereotype.Component;

@Component
public class DefaultImportJobRetryStrategy implements ImportJobRetryStrategy {

    private final ImportJobTrackingProperties properties;

    public DefaultImportJobRetryStrategy(ImportJobTrackingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean canRetry(ImportJobTracking tracking) {
        return tracking.status() == ImportJobTrackingStatus.FAILED
                && tracking.retryCount() < effectiveMaxRetries(tracking);
    }

    @Override
    public void validateRetry(ImportJobTracking tracking) {
        if (!canRetry(tracking)) {
            throw new ImportJobRetryNotAllowedException(
                    tracking.id(),
                    tracking.retryCount(),
                    effectiveMaxRetries(tracking));
        }
    }

    private int effectiveMaxRetries(ImportJobTracking tracking) {
        return tracking.maxRetries() > 0 ? tracking.maxRetries() : properties.defaultMaxRetries();
    }
}
