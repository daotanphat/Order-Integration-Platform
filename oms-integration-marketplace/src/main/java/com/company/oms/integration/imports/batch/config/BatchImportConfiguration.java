package com.company.oms.integration.imports.batch.config;

import java.util.concurrent.Executor;

import com.company.oms.integration.imports.batch.failure.BatchFailureStrategy;
import com.company.oms.integration.imports.batch.failure.ContinueOnChunkFailureStrategy;
import com.company.oms.integration.imports.batch.failure.FailFastBatchFailureStrategy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
@EnableConfigurationProperties(BatchImportProperties.class)
public class BatchImportConfiguration {

    @Bean
    public BatchFailureStrategy batchFailureStrategy(BatchImportProperties properties) {
        return switch (properties.failureMode()) {
            case CONTINUE_ON_CHUNK_FAILURE -> new ContinueOnChunkFailureStrategy();
            case FAIL_FAST -> new FailFastBatchFailureStrategy();
        };
    }

    @Bean(name = "bulkImportExecutor")
    public Executor bulkImportExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("bulk-import-");
        executor.initialize();
        return executor;
    }
}
