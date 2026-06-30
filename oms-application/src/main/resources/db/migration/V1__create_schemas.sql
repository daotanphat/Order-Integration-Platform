-- Phase 7: infrastructure bootstrap only — bounded context schemas.
-- Business tables are added in later phases.

CREATE SCHEMA IF NOT EXISTS platform;
CREATE SCHEMA IF NOT EXISTS integration;
CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS "order";
CREATE SCHEMA IF NOT EXISTS inventory;
CREATE SCHEMA IF NOT EXISTS fulfillment;
CREATE SCHEMA IF NOT EXISTS returns;
CREATE SCHEMA IF NOT EXISTS analytics;
CREATE SCHEMA IF NOT EXISTS staging;

COMMENT ON SCHEMA platform IS 'Outbox, API clients, ShedLock, processed events';
COMMENT ON SCHEMA integration IS 'Import messages, marketplace accounts, sync outbox';
COMMENT ON SCHEMA catalog IS 'Product, SKU, channel listings';
COMMENT ON SCHEMA "order" IS 'Canonical orders and order events';
COMMENT ON SCHEMA inventory IS 'Stock positions, reservations, ledger';
COMMENT ON SCHEMA fulfillment IS 'Fulfillment orders and shipments';
COMMENT ON SCHEMA returns IS 'Returns and refunds (phase 2)';
COMMENT ON SCHEMA analytics IS 'CQRS read models';
COMMENT ON SCHEMA staging IS 'UNLOGGED bulk import staging';
