-- Ledger for bulk chunk failures + category-based retry / export

CREATE TABLE IF NOT EXISTS integration.batch_chunk_failure (
    id                  UUID PRIMARY KEY,
    import_job_id       UUID NOT NULL,
    chunk_index         INTEGER NOT NULL,
    from_row            INTEGER NOT NULL,
    to_row              INTEGER NOT NULL,
    category            VARCHAR(32) NOT NULL,
    status              VARCHAR(32) NOT NULL,
    attempt_count       SMALLINT NOT NULL DEFAULT 0,
    max_attempts        SMALLINT NOT NULL DEFAULT 3,
    next_retry_at       TIMESTAMPTZ,
    error_code          VARCHAR(64),
    error_message       TEXT,
    chunk_payload_json  JSONB NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_batch_chunk_failure_job
    ON integration.batch_chunk_failure (import_job_id, status);

CREATE INDEX idx_batch_chunk_failure_retry
    ON integration.batch_chunk_failure (status, next_retry_at)
    WHERE status = 'PENDING_RETRY';
