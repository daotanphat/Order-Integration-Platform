-- Shopee pull watermark + dedicated ingest API client (in-process accept)

INSERT INTO platform.api_client (
    id,
    client_name,
    api_key_hash,
    scopes,
    is_active
) VALUES (
    '01940000-0000-7000-8000-000000000002',
    'shopee-ingest',
    '0000000000000000000000000000000000000000000000000000000000000000',
    ARRAY['orders:import', 'orders:import:batch'],
    TRUE
)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS integration.shopee_pull_cursor (
    shop_id              BIGINT PRIMARY KEY,
    last_success_pull_to TIMESTAMPTZ NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
