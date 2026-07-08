-- UNLOGGED staging rows for bulk batch-import JDBC inserts (Zone B).

CREATE UNLOGGED TABLE staging.order_import_row (
    batch_id            UUID NOT NULL,
    row_num             INTEGER NOT NULL,
    raw_data            JSONB NOT NULL,
    validation_status   VARCHAR(16),
    error_message       TEXT,
    PRIMARY KEY (batch_id, row_num)
);

CREATE INDEX idx_order_import_row_batch ON staging.order_import_row (batch_id);
