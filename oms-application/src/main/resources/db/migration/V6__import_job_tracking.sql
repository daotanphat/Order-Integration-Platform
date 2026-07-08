-- Bulk import job lifecycle tracking (Zone B processing unit).

CREATE TABLE integration.import_job_tracking (
    id                  UUID PRIMARY KEY,
    batch_id            UUID REFERENCES integration.import_batch (id),
    correlation_id      UUID,
    status              VARCHAR(32) NOT NULL,
    total_orders        INTEGER NOT NULL,
    processed_orders    INTEGER NOT NULL DEFAULT 0,
    successful_orders   INTEGER NOT NULL DEFAULT 0,
    failed_orders       INTEGER NOT NULL DEFAULT 0,
    retry_count         SMALLINT NOT NULL DEFAULT 0,
    max_retries         SMALLINT NOT NULL DEFAULT 3,
    error_code          VARCHAR(64),
    error_message       TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    queued_at           TIMESTAMPTZ,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ
);

CREATE INDEX idx_import_job_tracking_status
    ON integration.import_job_tracking (status, created_at DESC);

CREATE INDEX idx_import_job_tracking_batch
    ON integration.import_job_tracking (batch_id);
