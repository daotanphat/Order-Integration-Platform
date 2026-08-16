package com.company.oms.integration.imports.batch.failure;

public enum ChunkFailureCategory {
    RETRYABLE,
    DATA,
    CONFLICT,
    FATAL
}
