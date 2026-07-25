-- MVP order + inventory reservation tables (non-partitioned).

CREATE TABLE "order".orders (
    id                      UUID PRIMARY KEY,
    order_key               VARCHAR(256) NOT NULL,
    channel                 VARCHAR(32) NOT NULL,
    marketplace_account_id  VARCHAR(128),
    external_order_id       VARCHAR(128) NOT NULL,
    status                  VARCHAR(32) NOT NULL,
    currency                CHAR(3) NOT NULL,
    total_amount            NUMERIC(19, 4) NOT NULL,
    buyer_snapshot          JSONB NOT NULL,
    shipping_address        JSONB NOT NULL,
    import_job_id           UUID,
    correlation_id          UUID,
    confirmed_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    version                 INTEGER NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uk_orders_order_key ON "order".orders (order_key);
CREATE UNIQUE INDEX uk_orders_external
    ON "order".orders (channel, COALESCE(marketplace_account_id, ''), external_order_id);
CREATE INDEX idx_orders_import_job ON "order".orders (import_job_id);
CREATE INDEX idx_orders_status_created ON "order".orders (status, created_at DESC);

CREATE TABLE "order".order_lines (
    id              UUID PRIMARY KEY,
    order_id        UUID NOT NULL REFERENCES "order".orders (id),
    line_number     SMALLINT NOT NULL,
    sku_code        VARCHAR(64) NOT NULL,
    quantity        INTEGER NOT NULL CHECK (quantity > 0),
    unit_price      NUMERIC(19, 4) NOT NULL,
    line_total      NUMERIC(19, 4) NOT NULL,
    channel_line_id VARCHAR(128),
    line_status     VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_order_lines_number UNIQUE (order_id, line_number)
);

CREATE INDEX idx_order_lines_order ON "order".order_lines (order_id);
CREATE INDEX idx_order_lines_sku ON "order".order_lines (sku_code);

CREATE TABLE inventory.reservations (
    id          UUID PRIMARY KEY,
    order_id    UUID NOT NULL,
    sku_code    VARCHAR(64) NOT NULL,
    quantity    INTEGER NOT NULL CHECK (quantity > 0),
    status      VARCHAR(32) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_reservations_order ON inventory.reservations (order_id);
