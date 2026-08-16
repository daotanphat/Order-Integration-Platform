package com.company.oms.integration.imports.batch.failure;

public enum ChunkFailureStatus {
    PENDING_RETRY,
    AWAITING_FIX,
    BLOCKED,
    RESOLVED,
    RESOLVED_SKIPPED,
    EXHAUSTED
}
