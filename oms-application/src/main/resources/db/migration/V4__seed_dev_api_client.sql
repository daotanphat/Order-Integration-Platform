-- Dev partner: use Authorization: Bearer dev-api-key-change-me
INSERT INTO platform.api_client (
    id,
    client_name,
    api_key_hash,
    scopes,
    is_active
) VALUES (
    '01940000-0000-7000-8000-000000000001',
    'dev-partner',
    '57888d36c4bb8679dc293f271f58b485e8485828a3ca1911187ddcb804306683',
    ARRAY['orders:import', 'orders:import:batch'],
    TRUE
);
