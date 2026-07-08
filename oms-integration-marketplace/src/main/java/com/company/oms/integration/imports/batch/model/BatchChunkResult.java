package com.company.oms.integration.imports.batch.model;

public record BatchChunkResult(
        int chunkIndex,
        int rowsInserted,
        boolean success,
        String errorMessage
) {
    public static BatchChunkResult success(int chunkIndex, int rowsInserted) {
        return new BatchChunkResult(chunkIndex, rowsInserted, true, null);
    }

    public static BatchChunkResult failure(int chunkIndex, int attemptedRows, String errorMessage) {
        return new BatchChunkResult(chunkIndex, 0, false, errorMessage);
    }
}
