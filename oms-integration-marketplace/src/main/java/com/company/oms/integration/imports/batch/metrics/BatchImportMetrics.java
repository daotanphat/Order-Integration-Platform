package com.company.oms.integration.imports.batch.metrics;

import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.model.BatchImportExecutionResult;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class BatchImportMetrics {

    private static final String METRIC_PREFIX = "oms.batch.import";

    private final MeterRegistry meterRegistry;

    public BatchImportMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public Timer.Sample startJobTimer() {
        return Timer.start(meterRegistry);
    }

    public void recordJobCompleted(UUID importJobId, BatchImportExecutionResult result, Timer.Sample sample) {
        sample.stop(Timer.builder(METRIC_PREFIX + ".job.duration")
                .description("Duration of a full bulk import job")
                .tag("importJobId", importJobId.toString())
                .tag("fullySuccessful", String.valueOf(result.isFullySuccessful()))
                .register(meterRegistry));

        meterRegistry.counter(METRIC_PREFIX + ".jobs.total",
                "fullySuccessful", String.valueOf(result.isFullySuccessful()))
                .increment();

        meterRegistry.counter(METRIC_PREFIX + ".chunks.total").increment(result.totalChunks());
        meterRegistry.counter(METRIC_PREFIX + ".chunks.success").increment(result.successfulChunks());
        meterRegistry.counter(METRIC_PREFIX + ".chunks.failed").increment(result.failedChunks());
        meterRegistry.counter(METRIC_PREFIX + ".rows.inserted").increment(result.rowsInserted());
    }

    public void recordChunkSuccess(BatchChunk chunk, long durationNanos) {
        meterRegistry.timer(METRIC_PREFIX + ".chunk.duration",
                        "result", "success")
                .record(durationNanos, TimeUnit.NANOSECONDS);

        meterRegistry.counter(METRIC_PREFIX + ".chunk.rows.inserted").increment(chunk.size());
    }

    public void recordChunkFailure(BatchChunk chunk, long durationNanos) {
        meterRegistry.timer(METRIC_PREFIX + ".chunk.duration",
                        "result", "failure")
                .record(durationNanos, TimeUnit.NANOSECONDS);
    }
}
