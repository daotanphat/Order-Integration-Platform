CREATE TABLE integration.import_batch (
    id              UUID PRIMARY KEY,
    api_client_id   UUID NOT NULL,
    idempotency_key VARCHAR(256) NOT NULL,
    source          VARCHAR(64) NOT NULL DEFAULT 'REST_API',
    status          VARCHAR(32) NOT NULL,
    total_rows      INTEGER NOT NULL DEFAULT 0,
    accepted_rows   INTEGER NOT NULL DEFAULT 0,
    correlation_id  UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    completed_at    TIMESTAMPTZ
);

CREATE UNIQUE INDEX uk_import_batch_idempotency
    ON integration.import_batch (api_client_id, idempotency_key);

CREATE TABLE integration.integration_message (
    id                      UUID PRIMARY KEY,
    batch_id                UUID REFERENCES integration.import_batch (id),
    received_at             TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    api_client_id           UUID NOT NULL,
    channel                 VARCHAR(32) NOT NULL,
    message_type            VARCHAR(64) NOT NULL DEFAULT 'ORDER_IMPORT',
    idempotency_key         VARCHAR(256) NOT NULL,
    external_reference      VARCHAR(128),
    raw_payload             JSONB NOT NULL,
    status                  VARCHAR(32) NOT NULL,
    error_code              VARCHAR(64),
    error_message           TEXT,
    processed_at            TIMESTAMPTZ,
    correlation_id          UUID,
    retry_count             SMALLINT NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE UNIQUE INDEX uk_integration_message_idempotency
    ON integration.integration_message (api_client_id, idempotency_key);

CREATE INDEX idx_integration_message_batch ON integration.integration_message (batch_id);
CREATE INDEX idx_integration_message_status ON integration.integration_message (status, received_at DESC);
CREATE INDEX idx_integration_message_external
    ON integration.integration_message (channel, external_reference);
