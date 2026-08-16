-- Grant bulk import scope to existing API clients (Feature B).

UPDATE platform.api_client
SET scopes = ARRAY(
    SELECT DISTINCT unnest(scopes || ARRAY['orders:import:bulk']::text[])
)
WHERE is_active = TRUE
  AND NOT ('orders:import:bulk' = ANY (scopes));
