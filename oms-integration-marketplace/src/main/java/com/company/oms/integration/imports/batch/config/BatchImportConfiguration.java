package com.company.oms.integration.imports.batch.config;

import com.company.oms.integration.imports.batch.failure.BatchFailureStrategy;
import com.company.oms.integration.imports.batch.failure.ContinueOnChunkFailureStrategy;
import com.company.oms.integration.imports.batch.failure.FailFastBatchFailureStrategy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(BatchImportProperties.class)
public class BatchImportConfiguration {

    @Bean
    public BatchFailureStrategy batchFailureStrategy(BatchImportProperties properties) {
        return switch (properties.failureMode()) {
            case CONTINUE_ON_CHUNK_FAILURE -> new ContinueOnChunkFailureStrategy();
            case FAIL_FAST -> new FailFastBatchFailureStrategy();
        };
    }
}
