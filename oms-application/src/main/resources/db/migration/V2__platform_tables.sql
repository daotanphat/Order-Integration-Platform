CREATE TABLE platform.api_client (
    id              UUID PRIMARY KEY,
    client_name     VARCHAR(128) NOT NULL,
    api_key_hash    VARCHAR(256) NOT NULL,
    scopes          VARCHAR(256)[] NOT NULL,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    created_by      VARCHAR(128) NOT NULL DEFAULT 'SYSTEM',
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_by      VARCHAR(128) NOT NULL DEFAULT 'SYSTEM',
    version         INTEGER NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uk_api_client_key_hash ON platform.api_client (api_key_hash);

CREATE TABLE platform.outbox (
    id              UUID PRIMARY KEY,
    aggregate_type  VARCHAR(64) NOT NULL,
    aggregate_id    UUID NOT NULL,
    event_type      VARCHAR(128) NOT NULL,
    payload         JSONB NOT NULL,
    correlation_id  UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    sent_at         TIMESTAMPTZ,
    retry_count     SMALLINT NOT NULL DEFAULT 0,
    last_error      TEXT
);

CREATE INDEX idx_outbox_unsent ON platform.outbox (created_at) WHERE sent_at IS NULL;

CREATE TABLE platform.processed_event (
    event_id        UUID NOT NULL,
    consumer_name   VARCHAR(128) NOT NULL,
    processed_at    TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (event_id, consumer_name)
);
