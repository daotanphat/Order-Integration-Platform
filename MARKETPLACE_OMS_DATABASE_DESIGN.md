# Marketplace Aggregator OMS — Database Design

> **Status:** Database design (pre-implementation)  
> **Engine:** PostgreSQL 16+  
> **Basis:** [MARKETPLACE_OMS_BUSINESS_ANALYSIS.md](./MARKETPLACE_OMS_BUSINESS_ANALYSIS.md) · [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md)  
> **Convention:** Schema-per-bounded-context · No cross-schema FKs · UUID primary keys

---

## Table of Contents

1. [Design Principles](#1-design-principles)
2. [Schema Overview](#2-schema-overview)
3. [Standard Patterns](#3-standard-patterns)
4. [ER Diagram](#4-er-diagram)
5. [Table Definitions](#5-table-definitions)
6. [Indexes](#6-indexes)
7. [Partition Strategy](#7-partition-strategy)
8. [Audit Fields](#8-audit-fields)
9. [Optimistic Locking](#9-optimistic-locking)
10. [Batch Import Optimization](#10-batch-import-optimization)
11. [Future Scalability](#11-future-scalability)
12. [Migration & Operations](#12-migration--operations)

---

## 1. Design Principles

| Principle | Decision | Rationale |
|-----------|----------|-----------|
| **Schema-per-module** | 8 schemas in one database (`oms_db`) | Matches Maven modules; future DB-per-service = schema export |
| **No cross-schema FKs** | Logical references via UUID only | Services can split without FK teardown |
| **UUID v7 (or v4) PKs** | `UUID` generated application-side | Globally unique; safe for distributed IDs; v7 improves B-tree locality |
| **TIMESTAMPTZ everywhere** | UTC storage | Multi-region reporting; no DST bugs |
| **NUMERIC for money** | `NUMERIC(19,4)` | Exact decimal; never `FLOAT` |
| **JSONB for snapshots** | Buyer, address, raw metadata | Channel variance without wide nullable columns |
| **Append-only audit** | `order_event`, `inventory_ledger` | Compliance NFR-AUD-01; immutable history |
| **Outbox in platform** | Shared infra schema | Single poller; any module inserts |
| **Soft delete sparingly** | Hard delete forbidden on orders | `deleted_at` only on catalog/config entities |

---

## 2. Schema Overview

```text
oms_db
├── platform           # Outbox, processed events, ShedLock, API keys
├── integration        # Webhook payloads, marketplace accounts, sync jobs
├── catalog            # Product, SKU, channel listing map
├── order              # Orders, lines, notes, domain events
├── inventory          # Stock, reservations, ledger, channel allocation
├── fulfillment        # Fulfillment orders, shipments
├── returns            # Returns, refunds (Phase 2 — schema reserved)
├── analytics          # CQRS projections, facts, summaries
└── staging            # UNLOGGED bulk import tables (batch jobs only)
```

**Database roles (production):**

| Role | Schemas | Access |
|------|---------|--------|
| `oms_app` | all except `staging` | read/write OLTP |
| `oms_batch` | `staging` + write to target schemas | ETL/import jobs |
| `oms_readonly` | all | BI replica queries |
| `oms_migration` | all | Flyway only |

---

## 3. Standard Patterns

### 3.1 Auditable Entity Mixin

Applied to mutable master/aggregate tables:

```sql
-- Conceptual column set (not a physical table)
created_at    TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp()
created_by    VARCHAR(128) NOT NULL DEFAULT 'SYSTEM'
updated_at    TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp()
updated_by    VARCHAR(128) NOT NULL DEFAULT 'SYSTEM'
version       INTEGER      NOT NULL DEFAULT 0
```

### 3.2 Append-Only Event Mixin

```sql
occurred_at   TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp()
recorded_at   TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp()
correlation_id UUID
causation_id   UUID
actor         VARCHAR(128) NOT NULL DEFAULT 'SYSTEM'
```

### 3.3 Optimistic Lock Update Pattern

```sql
UPDATE order.orders
SET status = :newStatus,
    updated_at = clock_timestamp(),
    updated_by = :actor,
    version = version + 1
WHERE id = :id
  AND version = :expectedVersion;
-- application checks rows_affected = 1, else OptimisticLockException
```

### 3.4 Channel Enum (PostgreSQL DOMAIN or CHECK)

```sql
CREATE TYPE platform.channel_code AS ENUM (
    'SHOPEE', 'LAZADA', 'TIKTOK', 'WEBSITE'
);
```

Stored in `platform` schema; other schemas reference `platform.channel_code`.

---

## 4. ER Diagram

### 4.1 Full Logical ER (Cross-Schema)

```mermaid
erDiagram
  MARKETPLACE_ACCOUNT ||--o{ INTEGRATION_MESSAGE : receives
  MARKETPLACE_ACCOUNT ||--o{ CHANNEL_LISTING : owns

  PRODUCT ||--|{ SKU : has
  SKU ||--o{ CHANNEL_LISTING : listed_as
  SKU ||--o{ STOCK_POSITION : stocked
  WAREHOUSE ||--o{ STOCK_POSITION : holds

  ORDER ||--|{ ORDER_LINE : contains
  ORDER ||--o{ ORDER_NOTE : has
  ORDER ||--o{ ORDER_EVENT : emits
  ORDER_LINE ||--o| RESERVATION : reserves

  ORDER ||--o{ FULFILLMENT_ORDER : triggers
  FULFILLMENT_ORDER ||--o{ SHIPMENT : ships
  SHIPMENT ||--|{ SHIPMENT_LINE : contains

  ORDER ||--o{ RETURN_REQUEST : may_have
  RETURN_REQUEST ||--o| REFUND : may_have

  STOCK_POSITION ||--o{ INVENTORY_LEDGER : logs
  SKU ||--o{ CHANNEL_STOCK_ALLOCATION : allocates

  ORDER ||--o| ORDER_FACT : projects_to
  OUTBOX }o--|| ORDER : publishes

  MARKETPLACE_ACCOUNT {
    uuid id PK
    platform_channel_code channel
    varchar shop_id
    varchar region
  }

  INTEGRATION_MESSAGE {
    uuid id PK
    uuid marketplace_account_id
    varchar idempotency_key UK
    jsonb raw_payload
    varchar status
  }

  PRODUCT {
    uuid id PK
    varchar product_code UK
    varchar name
  }

  SKU {
    uuid id PK
    uuid product_id FK
    varchar sku_code UK
    int version
  }

  CHANNEL_LISTING {
    uuid id PK
    uuid sku_id
    uuid marketplace_account_id
    varchar external_listing_id
  }

  WAREHOUSE {
    uuid id PK
    varchar code UK
  }

  STOCK_POSITION {
    uuid id PK
    uuid sku_id
    uuid warehouse_id
    int on_hand
    int reserved
    int safety_stock
    int version
  }

  RESERVATION {
    uuid id PK
    uuid order_line_id
    uuid stock_position_id
    int quantity
    varchar status
  }

  INVENTORY_LEDGER {
    uuid id PK
    uuid stock_position_id
    varchar movement_type
    int quantity_delta
  }

  ORDER {
    uuid id PK
    timestamptz created_at PK
    platform_channel_code channel
    varchar external_order_id
    uuid marketplace_account_id
    varchar status
    int version
  }

  ORDER_LINE {
    uuid id PK
    uuid order_id
    timestamptz order_created_at
    uuid sku_id
    int quantity
    numeric unit_price
  }

  ORDER_EVENT {
    uuid id PK
    uuid order_id
    varchar event_type
    jsonb payload
  }

  FULFILLMENT_ORDER {
    uuid id PK
    uuid order_id
    varchar status
    int version
  }

  SHIPMENT {
    uuid id PK
    uuid fulfillment_order_id
    varchar tracking_number
  }

  OUTBOX {
    uuid id PK
    varchar aggregate_type
    uuid aggregate_id
    varchar event_type
    jsonb payload
  }

  ORDER_FACT {
    uuid order_id PK
    date order_date
    platform_channel_code channel
    numeric total_amount
  }
```

### 4.2 Per-Schema ER (Physical FKs Within Schema Only)

```mermaid
erDiagram
  subgraph order_schema [order]
    ORDER ||--|{ ORDER_LINE : order_id_order_created_at
    ORDER ||--o{ ORDER_NOTE : order_id_order_created_at
    ORDER ||--o{ ORDER_EVENT : order_id_order_created_at
  end

  subgraph catalog_schema [catalog]
    PRODUCT ||--|{ SKU : product_id
    SKU ||--o{ CHANNEL_LISTING : sku_id
  end

  subgraph inventory_schema [inventory]
    WAREHOUSE ||--o{ STOCK_POSITION : warehouse_id
    STOCK_POSITION ||--o{ RESERVATION : stock_position_id
    STOCK_POSITION ||--o{ INVENTORY_LEDGER : stock_position_id
    SKU ||--o{ CHANNEL_STOCK_ALLOCATION : sku_id_logical
  end

  subgraph fulfillment_schema [fulfillment]
    FULFILLMENT_ORDER ||--o{ SHIPMENT : fulfillment_order_id
    SHIPMENT ||--|{ SHIPMENT_LINE : shipment_id
  end
```

**Note:** `inventory.CHANNEL_STOCK_ALLOCATION.sku_id` has **no FK** to `catalog.sku` — logical reference only.

---

## 5. Table Definitions

### 5.1 Schema: `platform`

#### `platform.channel_code` (ENUM)

Already defined in §3.4.

#### `platform.outbox`

Reliable event publication. High write volume; purge sent rows aggressively.

| Column | Type | Constraints | Description |
|--------|------|-------------|-------------|
| `id` | UUID | PK | Event id (= `eventId` in envelope) |
| `aggregate_type` | VARCHAR(64) | NOT NULL | e.g. `ORDER`, `INVENTORY` |
| `aggregate_id` | UUID | NOT NULL | Root aggregate id |
| `event_type` | VARCHAR(128) | NOT NULL | e.g. `OrderConfirmed.v1` |
| `payload` | JSONB | NOT NULL | Full event envelope |
| `correlation_id` | UUID | | Trace id |
| `created_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() | Insert time |
| `sent_at` | TIMESTAMPTZ | | NULL until published |
| `retry_count` | SMALLINT | NOT NULL DEFAULT 0 | |
| `last_error` | TEXT | | Last publish failure |

#### `platform.processed_event`

Idempotent consumer dedup (DB fallback when Redis unavailable).

| Column | Type | Constraints |
|--------|------|-------------|
| `event_id` | UUID | PK |
| `consumer_name` | VARCHAR(128) | PK |
| `processed_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |

#### `platform.shedlock`

Distributed scheduler lock.

| Column | Type | Constraints |
|--------|------|-------------|
| `name` | VARCHAR(64) | PK |
| `lock_until` | TIMESTAMPTZ | NOT NULL |
| `locked_at` | TIMESTAMPTZ | NOT NULL |
| `locked_by` | VARCHAR(255) | NOT NULL |

#### `platform.api_client`

Website / integration API keys.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `client_name` | VARCHAR(128) | NOT NULL |
| `api_key_hash` | VARCHAR(256) | NOT NULL UNIQUE |
| `scopes` | VARCHAR(256)[] | NOT NULL |
| `is_active` | BOOLEAN | NOT NULL DEFAULT true |
| + audit mixin | | |

---

### 5.2 Schema: `integration`

#### `integration.marketplace_account`

| Column | Type | Constraints | Description |
|--------|------|-------------|-------------|
| `id` | UUID | PK | |
| `channel` | platform.channel_code | NOT NULL | |
| `shop_id` | VARCHAR(64) | NOT NULL | External shop identifier |
| `shop_name` | VARCHAR(256) | | |
| `region` | VARCHAR(8) | NOT NULL | SG, TH, VN, etc. |
| `credentials_ref` | VARCHAR(512) | NOT NULL | Vault/secret pointer — **not** raw token |
| `webhook_secret_ref` | VARCHAR(512) | | |
| `is_active` | BOOLEAN | NOT NULL DEFAULT true | |
| `last_polled_at` | TIMESTAMPTZ | | Polling cursor metadata |
| `poll_cursor` | JSONB | | Opaque per-channel cursor |
| + audit mixin + `version` | | | Optimistic lock on config updates |

**Unique:** `(channel, shop_id, region)`

#### `integration.integration_message`

Inbound raw payloads — largest table over time.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `received_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() — **partition key** |
| `marketplace_account_id` | UUID | NOT NULL |
| `channel` | platform.channel_code | NOT NULL |
| `message_type` | VARCHAR(64) | NOT NULL | ORDER_CREATED, ORDER_UPDATED, etc. |
| `idempotency_key` | VARCHAR(256) | NOT NULL |
| `external_reference` | VARCHAR(128) | | Channel order id if known |
| `raw_payload` | JSONB | NOT NULL |
| `payload_hash` | CHAR(64) | | SHA-256 for dedup assist |
| `headers` | JSONB | | HTTP headers snapshot |
| `status` | VARCHAR(32) | NOT NULL | RECEIVED, PROCESSING, PROCESSED, FAILED, ARCHIVED |
| `error_message` | TEXT | | |
| `processed_at` | TIMESTAMPTZ | | |
| `order_id` | UUID | | Logical link after processing |
| `retry_count` | SMALLINT | NOT NULL DEFAULT 0 |
| `correlation_id` | UUID | | |

**Unique:** `(channel, idempotency_key)` — global dedup

#### `integration.sync_outbox`

Outbound marketplace / downstream commands (optional split from `platform.outbox` for integration-specific retry policies).

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `target` | VARCHAR(32) | NOT NULL | SHOPEE, LAZADA, ERP, etc. |
| `operation` | VARCHAR(64) | NOT NULL | UPDATE_STOCK, SHIP_ORDER |
| `reference_id` | UUID | NOT NULL | order_id / sku_id |
| `payload` | JSONB | NOT NULL |
| `created_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| `sent_at` | TIMESTAMPTZ | |
| `status` | VARCHAR(32) | NOT NULL DEFAULT 'PENDING' |
| `retry_count` | SMALLINT | NOT NULL DEFAULT 0 |
| `last_error` | TEXT | |

#### `integration.sync_status_log`

Append-only log of external API calls.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `sync_outbox_id` | UUID | |
| `target` | VARCHAR(32) | NOT NULL |
| `http_status` | SMALLINT | |
| `request_summary` | JSONB | |
| `response_summary` | JSONB | |
| `occurred_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |

---

### 5.3 Schema: `catalog`

#### `catalog.product`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `product_code` | VARCHAR(64) | NOT NULL UNIQUE |
| `name` | VARCHAR(512) | NOT NULL |
| `description` | TEXT | |
| `brand` | VARCHAR(128) | |
| `category` | VARCHAR(128) | |
| `is_active` | BOOLEAN | NOT NULL DEFAULT true |
| `deleted_at` | TIMESTAMPTZ | Soft delete |
| + audit mixin + `version` | | |

#### `catalog.sku`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `product_id` | UUID | NOT NULL FK → catalog.product |
| `sku_code` | VARCHAR(64) | NOT NULL UNIQUE |
| `barcode` | VARCHAR(64) | |
| `name` | VARCHAR(256) | |
| `weight_grams` | INTEGER | |
| `is_active` | BOOLEAN | NOT NULL DEFAULT true |
| `deleted_at` | TIMESTAMPTZ | |
| + audit mixin + `version` | | |

#### `catalog.channel_listing`

Maps internal SKU to marketplace listing.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `sku_id` | UUID | NOT NULL FK → catalog.sku |
| `marketplace_account_id` | UUID | NOT NULL — logical FK |
| `channel` | platform.channel_code | NOT NULL |
| `external_listing_id` | VARCHAR(128) | NOT NULL |
| `external_variant_id` | VARCHAR(128) | |
| `listing_url` | VARCHAR(1024) | |
| `is_active` | BOOLEAN | NOT NULL DEFAULT true |
| + audit mixin + `version` | | |

**Unique:** `(marketplace_account_id, external_listing_id, external_variant_id)`

---

### 5.4 Schema: `order`

#### `order.orders` (partitioned — see §7)

| Column | Type | Constraints | Description |
|--------|------|-------------|-------------|
| `id` | UUID | PK (composite) | |
| `created_at` | TIMESTAMPTZ | PK (composite), partition key | Order placement time |
| `channel` | platform.channel_code | NOT NULL | |
| `marketplace_account_id` | UUID | | NULL for WEBSITE |
| `external_order_id` | VARCHAR(128) | NOT NULL | Channel-native id |
| `status` | VARCHAR(32) | NOT NULL | State machine value |
| `currency` | CHAR(3) | NOT NULL DEFAULT 'SGD' | ISO 4217 |
| `subtotal_amount` | NUMERIC(19,4) | NOT NULL | |
| `discount_amount` | NUMERIC(19,4) | NOT NULL DEFAULT 0 | |
| `shipping_amount` | NUMERIC(19,4) | NOT NULL DEFAULT 0 | |
| `tax_amount` | NUMERIC(19,4) | NOT NULL DEFAULT 0 | |
| `total_amount` | NUMERIC(19,4) | NOT NULL | |
| `buyer_snapshot` | JSONB | NOT NULL | Name, phone, email at order time |
| `shipping_address` | JSONB | NOT NULL | Normalized address |
| `payment_snapshot` | JSONB | | Method, paid amount, fees |
| `channel_metadata` | JSONB | | Non-canonical channel fields |
| `integration_message_id` | UUID | | Source message |
| `correlation_id` | UUID | | |
| `confirmed_at` | TIMESTAMPTZ | | |
| `shipped_at` | TIMESTAMPTZ | | |
| `closed_at` | TIMESTAMPTZ | | |
| + audit mixin + `version` | | | Optimistic lock |

**Unique:** `(channel, marketplace_account_id, external_order_id, created_at)` — partition key included for PG uniqueness on partitioned tables

#### `order.order_lines` (partitioned by `order_created_at`)

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `order_id` | UUID | NOT NULL |
| `order_created_at` | TIMESTAMPTZ | NOT NULL — partition key, FK composite |
| `line_number` | SMALLINT | NOT NULL |
| `sku_id` | UUID | NOT NULL — logical FK → catalog.sku |
| `sku_code` | VARCHAR(64) | NOT NULL | Denormalized snapshot |
| `product_name` | VARCHAR(512) | NOT NULL | Snapshot |
| `quantity` | INTEGER | NOT NULL CHECK (quantity > 0) |
| `unit_price` | NUMERIC(19,4) | NOT NULL |
| `discount_amount` | NUMERIC(19,4) | NOT NULL DEFAULT 0 |
| `tax_amount` | NUMERIC(19,4) | NOT NULL DEFAULT 0 |
| `line_total` | NUMERIC(19,4) | NOT NULL |
| `line_status` | VARCHAR(32) | NOT NULL | OPEN, CANCELLED, SHIPPED |
| `channel_line_id` | VARCHAR(128) | | |
| `created_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**FK:** `(order_id, order_created_at)` → `order.orders(id, created_at)` ON DELETE RESTRICT

**Unique:** `(order_id, order_created_at, line_number)`

#### `order.order_notes`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `order_id` | UUID | NOT NULL |
| `order_created_at` | TIMESTAMPTZ | NOT NULL |
| `note_type` | VARCHAR(32) | NOT NULL | CS, OPS, SYSTEM |
| `content` | TEXT | NOT NULL |
| `created_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| `created_by` | VARCHAR(128) | NOT NULL |

**FK:** `(order_id, order_created_at)` → `order.orders`

#### `order.order_events` (append-only, partitioned)

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `occurred_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() — partition key |
| `order_id` | UUID | NOT NULL |
| `order_created_at` | TIMESTAMPTZ | NOT NULL |
| `event_type` | VARCHAR(64) | NOT NULL |
| `from_status` | VARCHAR(32) | |
| `to_status` | VARCHAR(32) | |
| `payload` | JSONB | | |
| `correlation_id` | UUID | |
| `actor` | VARCHAR(128) | NOT NULL DEFAULT 'SYSTEM' |
| `recorded_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**No `updated_at` / `version`** — immutable.

---

### 5.5 Schema: `inventory`

#### `inventory.warehouse`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `code` | VARCHAR(32) | NOT NULL UNIQUE |
| `name` | VARCHAR(256) | NOT NULL |
| `address` | JSONB | |
| `is_active` | BOOLEAN | NOT NULL DEFAULT true |
| + audit mixin + `version` | | |

#### `inventory.stock_position`

Aggregate root for stock — **optimistic lock critical path**.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `sku_id` | UUID | NOT NULL — logical FK |
| `warehouse_id` | UUID | NOT NULL FK → inventory.warehouse |
| `on_hand` | INTEGER | NOT NULL DEFAULT 0 CHECK (on_hand >= 0) |
| `reserved` | INTEGER | NOT NULL DEFAULT 0 CHECK (reserved >= 0) |
| `safety_stock` | INTEGER | NOT NULL DEFAULT 0 |
| `incoming` | INTEGER | NOT NULL DEFAULT 0 | PO in transit (Phase 3) |
| + audit mixin + `version` | | |

**Generated (optional STORED):** `available = on_hand - reserved - safety_stock` — prefer application ATP calc for flexibility.

**Unique:** `(sku_id, warehouse_id)`

#### `inventory.reservation`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `stock_position_id` | UUID | NOT NULL FK → stock_position |
| `order_line_id` | UUID | NOT NULL — logical FK |
| `order_id` | UUID | NOT NULL |
| `sku_id` | UUID | NOT NULL |
| `quantity` | INTEGER | NOT NULL CHECK (quantity > 0) |
| `status` | VARCHAR(32) | NOT NULL | ACTIVE, COMMITTED, RELEASED, EXPIRED |
| `expires_at` | TIMESTAMPTZ | | Optional TTL |
| `created_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| `released_at` | TIMESTAMPTZ | | |

**Unique partial:** `(order_line_id) WHERE status = 'ACTIVE'` — one active reservation per line

#### `inventory.inventory_ledger` (append-only, partitioned)

Double-entry style movement log — source of truth for audits.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `occurred_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() — partition key |
| `stock_position_id` | UUID | NOT NULL |
| `sku_id` | UUID | NOT NULL |
| `warehouse_id` | UUID | NOT NULL |
| `movement_type` | VARCHAR(32) | NOT NULL | RECEIPT, SALE, RESERVE, RELEASE, ADJUST, RETURN |
| `quantity_delta` | INTEGER | NOT NULL | Signed |
| `on_hand_after` | INTEGER | NOT NULL | Snapshot |
| `reserved_after` | INTEGER | NOT NULL | Snapshot |
| `reference_type` | VARCHAR(32) | | ORDER, ADJUSTMENT, RETURN |
| `reference_id` | UUID | | |
| `reason_code` | VARCHAR(64) | | |
| `actor` | VARCHAR(128) | NOT NULL DEFAULT 'SYSTEM' |
| `correlation_id` | UUID | | |

#### `inventory.channel_stock_allocation`

Optional per-channel caps.

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `sku_id` | UUID | NOT NULL |
| `warehouse_id` | UUID | NOT NULL FK |
| `channel` | platform.channel_code | NOT NULL |
| `allocated_quantity` | INTEGER | NOT NULL DEFAULT 0 |
| `consumed_quantity` | INTEGER | NOT NULL DEFAULT 0 |
| + audit mixin + `version` | | |

**Unique:** `(sku_id, warehouse_id, channel)`

---

### 5.6 Schema: `fulfillment`

#### `fulfillment.fulfillment_orders`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `order_id` | UUID | NOT NULL — logical FK |
| `order_created_at` | TIMESTAMPTZ | NOT NULL |
| `warehouse_id` | UUID | NOT NULL — logical FK |
| `status` | VARCHAR(32) | NOT NULL | CREATED, PICKING, PACKED, SHIPPED, CANCELLED |
| `priority` | SMALLINT | NOT NULL DEFAULT 5 |
| `due_by` | TIMESTAMPTZ | | SLA |
| + audit mixin + `version` | | |

#### `fulfillment.fulfillment_lines`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `fulfillment_order_id` | UUID | NOT NULL FK |
| `order_line_id` | UUID | NOT NULL |
| `sku_id` | UUID | NOT NULL |
| `quantity` | INTEGER | NOT NULL |
| `picked_quantity` | INTEGER | NOT NULL DEFAULT 0 |

#### `fulfillment.shipments`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `fulfillment_order_id` | UUID | NOT NULL FK |
| `carrier_code` | VARCHAR(32) | NOT NULL |
| `tracking_number` | VARCHAR(128) | |
| `shipped_at` | TIMESTAMPTZ | |
| `delivered_at` | TIMESTAMPTZ | |
| `status` | VARCHAR(32) | NOT NULL |
| + audit mixin + `version` | | |

#### `fulfillment.shipment_lines`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `shipment_id` | UUID | NOT NULL FK |
| `fulfillment_line_id` | UUID | NOT NULL |
| `quantity` | INTEGER | NOT NULL |

---

### 5.7 Schema: `returns` (Phase 2)

#### `returns.return_requests`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `order_id` | UUID | NOT NULL |
| `order_created_at` | TIMESTAMPTZ | NOT NULL |
| `status` | VARCHAR(32) | NOT NULL |
| `reason_code` | VARCHAR(64) | NOT NULL |
| `external_return_id` | VARCHAR(128) | |
| + audit mixin + `version` | | |

#### `returns.return_lines`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `return_request_id` | UUID | NOT NULL FK |
| `order_line_id` | UUID | NOT NULL |
| `quantity` | INTEGER | NOT NULL |
| `condition` | VARCHAR(32) | | SELLABLE, DAMAGED |

#### `returns.refunds`

| Column | Type | Constraints |
|--------|------|-------------|
| `id` | UUID | PK |
| `return_request_id` | UUID | FK |
| `order_id` | UUID | NOT NULL |
| `amount` | NUMERIC(19,4) | NOT NULL |
| `currency` | CHAR(3) | NOT NULL |
| `status` | VARCHAR(32) | NOT NULL |
| `channel_sync_status` | VARCHAR(32) | |
| + audit mixin + `version` | | |

---

### 5.8 Schema: `analytics` (Read Models)

#### `analytics.order_fact` (partitioned by `order_date`)

Denormalized order for search and BI.

| Column | Type | Constraints |
|--------|------|-------------|
| `order_id` | UUID | PK |
| `order_date` | DATE | NOT NULL — partition key |
| `created_at` | TIMESTAMPTZ | NOT NULL |
| `channel` | platform.channel_code | NOT NULL |
| `marketplace_account_id` | UUID | |
| `external_order_id` | VARCHAR(128) | NOT NULL |
| `status` | VARCHAR(32) | NOT NULL |
| `total_amount` | NUMERIC(19,4) | NOT NULL |
| `currency` | CHAR(3) | NOT NULL |
| `line_count` | INTEGER | NOT NULL |
| `sku_codes` | TEXT[] | | GIN index for search |
| `buyer_name` | VARCHAR(256) | | Denormalized |
| `projected_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |

#### `analytics.daily_channel_summary`

| Column | Type | Constraints |
|--------|------|-------------|
| `summary_date` | DATE | PK |
| `channel` | platform.channel_code | PK |
| `order_count` | INTEGER | NOT NULL |
| `gross_revenue` | NUMERIC(19,4) | NOT NULL |
| `cancelled_count` | INTEGER | NOT NULL DEFAULT 0 |
| `projected_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |

#### `analytics.inventory_snapshot`

| Column | Type | Constraints |
|--------|------|-------------|
| `snapshot_date` | DATE | PK |
| `sku_id` | UUID | PK |
| `warehouse_id` | UUID | PK |
| `on_hand` | INTEGER | NOT NULL |
| `reserved` | INTEGER | NOT NULL |
| `available` | INTEGER | NOT NULL |

---

### 5.9 Schema: `staging` (Batch Import Only)

UNLOGGED tables — see §10.

#### `staging.order_import_batch`

| Column | Type | Constraints |
|--------|------|-------------|
| `batch_id` | UUID | PK |
| `source` | VARCHAR(64) | NOT NULL |
| `file_name` | VARCHAR(512) | |
| `status` | VARCHAR(32) | NOT NULL | LOADED, VALIDATING, MERGING, COMPLETED, FAILED |
| `row_count` | INTEGER | |
| `error_count` | INTEGER | DEFAULT 0 |
| `started_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| `completed_at` | TIMESTAMPTZ | |

#### `staging.order_import_row` (UNLOGGED)

| Column | Type | Constraints |
|--------|------|-------------|
| `batch_id` | UUID | NOT NULL |
| `row_num` | INTEGER | NOT NULL |
| `raw_data` | JSONB | NOT NULL |
| `validation_status` | VARCHAR(16) | | OK, ERROR |
| `error_message` | TEXT | |

**PK:** `(batch_id, row_num)`

#### `staging.catalog_import_row` (UNLOGGED)

Same pattern for SKU/catalog CSV loads.

---

## 6. Indexes

### 6.1 Index Design Principles

| Principle | Application |
|-----------|-------------|
| **Query-driven** | Every ops search path has a supporting index |
| **Partial indexes** | Filter `WHERE status IN (...)` for hot queues |
| **Covering indexes** | Include commonly selected columns with `INCLUDE` |
| **Avoid over-indexing staging** | Indexes on staging only during merge phase |
| **BRIN for time-series** | Large append-only partitions (optional complement to B-tree) |

### 6.2 `platform` Indexes

```sql
-- Outbox poller: unsent events FIFO
CREATE INDEX idx_outbox_unsent ON platform.outbox (created_at)
    WHERE sent_at IS NULL;

-- Aggregate lookup
CREATE INDEX idx_outbox_aggregate ON platform.outbox (aggregate_type, aggregate_id);
```

### 6.3 `integration` Indexes

```sql
-- Idempotency (also UNIQUE constraint)
CREATE UNIQUE INDEX uk_integration_message_idempotency
    ON integration.integration_message (channel, idempotency_key);

-- Ops: failed messages
CREATE INDEX idx_integration_message_failed
    ON integration.integration_message (received_at DESC)
    WHERE status = 'FAILED';

-- Reconciliation by external ref
CREATE INDEX idx_integration_message_external
    ON integration.integration_message (channel, external_reference, received_at DESC);

-- Sync outbox pending
CREATE INDEX idx_sync_outbox_pending
    ON integration.sync_outbox (created_at)
    WHERE status = 'PENDING';

-- Marketplace account lookup
CREATE UNIQUE INDEX uk_marketplace_account
    ON integration.marketplace_account (channel, shop_id, region);
```

### 6.4 `catalog` Indexes

```sql
CREATE UNIQUE INDEX uk_product_code ON catalog.product (product_code) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX uk_sku_code ON catalog.sku (sku_code) WHERE deleted_at IS NULL;
CREATE INDEX idx_sku_product ON catalog.sku (product_id);
CREATE INDEX idx_channel_listing_sku ON catalog.channel_listing (sku_id);
CREATE UNIQUE INDEX uk_channel_listing_external
    ON catalog.channel_listing (marketplace_account_id, external_listing_id, COALESCE(external_variant_id, ''));
CREATE INDEX idx_channel_listing_external_id
    ON catalog.channel_listing (external_listing_id);
```

### 6.5 `order` Indexes

```sql
-- Primary ops search: channel + status + date
CREATE INDEX idx_orders_channel_status_created
    ON order.orders (channel, status, created_at DESC);

-- External order lookup (webhook dedup / CS lookup)
CREATE UNIQUE INDEX uk_orders_external
    ON order.orders (channel, COALESCE(marketplace_account_id, '00000000-0000-0000-0000-000000000000'::uuid),
                     external_order_id, created_at);

-- Open orders queue (fulfillment)
CREATE INDEX idx_orders_unfulfilled
    ON order.orders (created_at)
    WHERE status IN ('CONFIRMED', 'ALLOCATED');

-- Correlation tracing
CREATE INDEX idx_orders_correlation ON order.orders (correlation_id);

-- Order lines by SKU (analytics / "orders containing SKU")
CREATE INDEX idx_order_lines_sku
    ON order.order_lines (sku_id, order_created_at DESC);

-- Order lines by order (FK support)
CREATE INDEX idx_order_lines_order
    ON order.order_lines (order_id, order_created_at);

-- Order events by order
CREATE INDEX idx_order_events_order
    ON order.order_events (order_id, order_created_at, occurred_at);
```

### 6.6 `inventory` Indexes

```sql
CREATE UNIQUE INDEX uk_stock_position_sku_wh
    ON inventory.stock_position (sku_id, warehouse_id);

-- Hot SKU reservation path
CREATE INDEX idx_reservation_active
    ON inventory.reservation (stock_position_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_reservation_order
    ON inventory.reservation (order_id);

CREATE UNIQUE INDEX uk_reservation_active_line
    ON inventory.reservation (order_line_id)
    WHERE status = 'ACTIVE';

-- Ledger by stock position
CREATE INDEX idx_ledger_stock_position
    ON inventory.inventory_ledger (stock_position_id, occurred_at DESC);

-- Ledger by reference (order trace)
CREATE INDEX idx_ledger_reference
    ON inventory.inventory_ledger (reference_type, reference_id);
```

### 6.7 `fulfillment` Indexes

```sql
CREATE INDEX idx_fulfillment_order_order
    ON fulfillment.fulfillment_orders (order_id, order_created_at);

CREATE INDEX idx_fulfillment_status
    ON fulfillment.fulfillment_orders (status, due_by)
    WHERE status NOT IN ('SHIPPED', 'CANCELLED');

CREATE INDEX idx_shipment_tracking
    ON fulfillment.shipments (tracking_number)
    WHERE tracking_number IS NOT NULL;
```

### 6.8 `analytics` Indexes

```sql
CREATE INDEX idx_order_fact_channel_date
    ON analytics.order_fact (channel, order_date DESC);

CREATE INDEX idx_order_fact_status
    ON analytics.order_fact (status, order_date DESC);

CREATE INDEX idx_order_fact_sku_codes
    ON analytics.order_fact USING GIN (sku_codes);

CREATE INDEX idx_order_fact_buyer_name
    ON analytics.order_fact (buyer_name varchar_pattern_ops);
```

---

## 7. Partition Strategy

### 7.1 Phased Approach

| Phase | Volume trigger | Action |
|-------|----------------|--------|
| **Phase 0 (MVP)** | &lt; 5M orders | Non-partitioned tables; simpler ops |
| **Phase 1** | 5M+ orders OR 12+ months data | Enable RANGE partitioning on hot tables |
| **Phase 2** | 50M+ rows in integration_message | Archive old partitions to cold storage |
| **Phase 3** | Analytics lag | Partition `analytics.order_fact` independently |

**Decision:** Design **partition-ready PKs now** (`created_at` in composite PK for orders) even if Phase 0 uses single partition — avoids painful migration later.

### 7.2 Partitioned Tables

| Table | Strategy | Partition Key | Granularity |
|-------|----------|---------------|-------------|
| `order.orders` | RANGE | `created_at` | Monthly |
| `order.order_lines` | RANGE | `order_created_at` | Monthly (align with orders) |
| `order.order_events` | RANGE | `occurred_at` | Monthly |
| `integration.integration_message` | RANGE | `received_at` | Monthly |
| `inventory.inventory_ledger` | RANGE | `occurred_at` | Monthly |
| `analytics.order_fact` | RANGE | `order_date` | Monthly |
| `platform.outbox` | RANGE (optional) | `created_at` | Weekly — purge sent |

### 7.3 Partition DDL Pattern (Conceptual)

```sql
CREATE TABLE order.orders (
    id              UUID NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
  -- ... columns ...
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

CREATE TABLE order.orders_2026_06
    PARTITION OF order.orders
    FOR VALUES FROM ('2026-06-01') TO ('2026-07-01');

-- Default catch-all (monitor — should be empty in prod)
CREATE TABLE order.orders_default
    PARTITION OF order.orders DEFAULT;
```

### 7.4 Child Table FK Rule

`order.order_lines` references parent composite key:

```sql
FOREIGN KEY (order_id, order_created_at)
    REFERENCES order.orders (id, created_at)
```

All child rows **must** carry `order_created_at` duplicated from parent — standard PostgreSQL partitioned FK pattern.

### 7.5 Partition Maintenance Jobs

| Job | Frequency | Action |
|-----|-----------|--------|
| `create_future_partitions` | Monthly | Create next 3 months partitions |
| `detach_old_partitions` | Quarterly | Detach partitions &gt; retention window |
| `archive_integration_payloads` | Weekly | Move `raw_payload` to S3; null in DB for partitions &gt; 90 days |
| `drop_outbox_sent` | Daily | Delete `platform.outbox` where `sent_at` &lt; now() - 7 days |

### 7.6 BRIN Supplement (Optional)

For append-only partitions with time-correlated inserts:

```sql
CREATE INDEX idx_order_events_occurred_brin
    ON order.order_events USING BRIN (occurred_at)
    WITH (pages_per_range = 128);
```

Low storage overhead on large historical partitions.

---

## 8. Audit Fields

### 8.1 Field Matrix by Table Type

| Table Type | created_at | created_by | updated_at | updated_by | version | Append-only log |
|------------|:----------:|:----------:|:----------:|:----------:|:-------:|:---------------:|
| Aggregate root (orders, stock_position) | ✓ | ✓ | ✓ | ✓ | ✓ | |
| Child entity (order_lines) | ✓ | — | — | — | — | |
| Config (marketplace_account, sku) | ✓ | ✓ | ✓ | ✓ | ✓ | |
| Event/ledger (order_events, inventory_ledger) | | | | | | ✓ `occurred_at`, `actor` |
| Read model (order_fact) | | | | | | ✓ `projected_at` only |
| Staging | ✓ | — | — | — | — | |

### 8.2 `created_by` / `updated_by` Values

| Value | Meaning |
|-------|---------|
| `SYSTEM` | Automated process (webhook, saga, scheduler) |
| `user:{uuid}` | Ops portal user |
| `api:{client_id}` | Website API client |
| `integration:{channel}` | Channel-specific processor |

### 8.3 Immutable Audit Trail

**Dual-layer audit for orders:**

1. **Row-level** — `updated_at`, `updated_by`, `version` on `order.orders`
2. **Event-level** — `order.order_events` captures every status transition with `from_status`, `to_status`, `payload`, `actor`

**Inventory audit:** `inventory_ledger` is authoritative; `stock_position` is current state snapshot only.

### 8.4 Trigger-Based `updated_at` (Optional)

```sql
-- Applied to auditable tables — keeps updated_at consistent
CREATE OR REPLACE FUNCTION platform.set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = clock_timestamp();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
```

**Decision:** Application sets `updated_by` explicitly; trigger only touches `updated_at` as safety net.

### 8.5 Retention Policy

| Data | Hot (OLTP) | Archive | Legal hold |
|------|------------|---------|------------|
| Orders | 24 months | 7 years cold | Flag per order |
| Integration raw payload | 90 days in PG | S3 7 years | |
| Inventory ledger | 36 months | 7 years | |
| Outbox (sent) | 7 days | — | |

---

## 9. Optimistic Locking

### 9.1 Tables with `version` Column

| Table | Why |
|-------|-----|
| `order.orders` | Concurrent status updates (saga, CS, integration) |
| `inventory.stock_position` | **Critical** — concurrent reservations on hot SKU |
| `catalog.sku` | Concurrent catalog sync |
| `catalog.channel_listing` | Listing map updates |
| `integration.marketplace_account` | Credential rotation |
| `fulfillment.fulfillment_orders` | WMS status race |
| `fulfillment.shipments` | Tracking updates |
| `returns.return_requests` | Phase 2 |

### 9.2 Tables WITHOUT `version`

| Table | Why |
|-------|-----|
| `order.order_lines` | Immutable after create except `line_status`; status via order aggregate |
| `inventory.reservation` | Lifecycle is insert + status update; guarded by partial unique index |
| `inventory.inventory_ledger` | Append-only |
| `order.order_events` | Append-only |
| `integration.integration_message` | Status machine with row-level lock on single message id |

### 9.3 Stock Reservation — Combined Strategy

```text
1. Redis distributed lock: lock:stock:{stock_position_id}  (short TTL)
2. SELECT ... FROM stock_position WHERE id = ? FOR UPDATE  (row lock in TX)
3. UPDATE stock_position SET reserved = reserved + ?, version = version + 1
       WHERE id = ? AND version = ?
4. INSERT reservation + inventory_ledger in same transaction
```

**Why both Redis and optimistic lock:** Redis reduces DB contention on flash sales; `version` is source-of-truth safety if Redis fails open.

### 9.4 Conflict Handling

| Scenario | Response |
|----------|----------|
| `version` mismatch on order | Retry saga step or return 409 to ops UI |
| `version` mismatch on stock | Retry reservation up to 3 times with jitter |
| Persistent conflict | Dead-letter + ops alert — possible oversell risk |

---

## 10. Batch Import Optimization

### 10.1 Use Cases

| Import type | Source | Volume |
|-------------|--------|--------|
| Historical orders | CSV / marketplace export | 100k–1M rows one-time |
| Catalog / SKU master | ERP export | 5k–50k SKUs |
| Inventory opening balance | WMS snapshot | Per SKU per warehouse |
| Integration backfill | Archived JSON payloads | Variable |

### 10.2 Staging Pipeline Architecture

```mermaid
flowchart LR
    FILE[CSV / JSON file]
    COPY[PostgreSQL COPY]
    STG[staging.* UNLOGGED]
    VAL[SQL validation queries]
    MERGE[INSERT SELECT batch]
    TGT[order / catalog / inventory]
    EVT[Emit bulk events]

    FILE --> COPY --> STG --> VAL --> MERGE --> TGT --> EVT
```

### 10.3 UNLOGGED Staging Tables

```sql
CREATE UNLOGGED TABLE staging.order_import_row ( ... );
```

| Benefit | Tradeoff |
|---------|----------|
| 2–5× faster bulk load | Data lost on crash — acceptable for reproducible imports |
| Minimal WAL pressure | Must re-load on failure |

### 10.4 COPY vs JDBC Batch

| Method | When | Throughput |
|--------|------|------------|
| `COPY FROM STDIN` | Initial load &gt; 10k rows | 50k–200k rows/sec |
| JDBC `addBatch()` + `reWriteBatchedInserts=true` | Medium batches, app-driven | 5k–20k rows/sec |
| Single-row INSERT | OLTP realtime path | &lt; 1k rows/sec |

**Decision:** Batch jobs use `COPY` into staging; application merges with `INSERT INTO ... SELECT ... WHERE validation_status = 'OK'`.

### 10.5 Merge Optimization Techniques

```sql
-- 1. Disable triggers on target only if audit trigger exists (re-enable after)
-- 2. Merge in chunks of 5,000 rows
INSERT INTO order.orders (id, created_at, ...)
SELECT gen_random_uuid(), (raw_data->>'created_at')::timestamptz, ...
FROM staging.order_import_row
WHERE batch_id = :batchId AND validation_status = 'OK'
  AND row_num BETWEEN :from AND :to
ON CONFLICT DO NOTHING;

-- 3. Bulk order_lines via single INSERT SELECT
-- 4. Defer analytics projection — emit one BulkImportCompleted event
```

### 10.6 Index Strategy During Bulk Load

| Phase | Indexes on target |
|-------|-------------------|
| Before COPY to staging | None on staging (PK only) |
| Before merge to production | Drop non-essential indexes on target partition (optional, &gt;500k rows) |
| After merge | `CREATE INDEX CONCURRENTLY` |

### 10.7 Transaction Boundaries

| Rule | Rationale |
|------|-----------|
| Merge 5k rows per transaction | Balance lock duration vs rollback blast radius |
| No outbox per row on bulk import | Single `BulkOrdersImported.v1` event per batch |
| `batch_id` on all imported rows | Traceability |

### 10.8 JDBC Batch Settings (Runtime OLTP)

For non-staging high-throughput ingest (webhook bursts):

```properties
spring.datasource.hikari.maximum-pool-size=20
spring.jpa.properties.hibernate.jdbc.batch_size=50
spring.jpa.properties.hibernate.order_inserts=true
spring.jpa.properties.hibernate.order_updates=true
spring.datasource.url=...?reWriteBatchedInserts=true
```

**Multi-row order insert pattern:** Insert `orders` then batch insert all `order_lines` in same transaction.

### 10.9 Validation in Staging

```sql
-- Example validation update
UPDATE staging.order_import_row SET
    validation_status = 'ERROR',
    error_message = 'Missing external_order_id'
WHERE batch_id = :batchId
  AND raw_data->>'external_order_id' IS NULL;
```

---

## 11. Future Scalability

### 11.1 Database Scaling Path

```mermaid
flowchart LR
    P0[Single PG instance schema-per-module]
    P1[Read replica for ops search]
    P2[Partition hot tables]
    P3[Archive to S3 + cold PG]
    P4[analytics DB split]
    P5[Service DB per context]

    P0 --> P1 --> P2 --> P3 --> P4 --> P5
```

### 11.2 Service Extraction Mapping

| Schema | Future database | Extraction notes |
|--------|-----------------|------------------|
| `order` | `order_db` | Partition exports by month |
| `inventory` | `inventory_db` | `sku_id` stays logical |
| `integration` | `integration_db` | Largest payload growth |
| `catalog` | `catalog_db` | Lower write rate |
| `analytics` | `warehouse_db` | Already CQRS-isolated |
| `platform` | Shared or API gateway | Outbox per service after split |

### 11.3 Read Replica Strategy

| Workload | Route |
|----------|-------|
| Ops order search (MVP) | Primary — indexed |
| Ops search (Phase 2) | Replica → `analytics.order_fact` |
| BI dashboards | Replica or analytics DB |
| Reporting exports | Replica with `max_standby_streaming_delay` tolerance |

### 11.4 Connection Pool Sizing (Moderate Load)

| Parameter | Value |
|-----------|-------|
| App instances | 3 |
| Pool per instance | 20 |
| Max PG connections | 100 (use PgBouncer if exceeded) |
| PgBouncer mode | Transaction pooling for workers |

### 11.5 Hot Row Mitigation

| Hot spot | Mitigation |
|----------|------------|
| Single SKU stock | Redis lock + serialize reservations |
| Outbox poller | `FOR UPDATE SKIP LOCKED` on unsent rows |
| `integration_message` insert burst | Partition + async processing |
| Sequence contention | UUID v7 instead of SERIAL |

### 11.6 Multi-Tenant Future (Optional)

Add `tenant_id UUID NOT NULL` to all aggregate tables:

- Include in unique constraints: `(tenant_id, channel, external_order_id)`
- Include in partition key if row counts demand: `(tenant_id, created_at)`
- Row-Level Security policies per tenant

**MVP:** Single tenant — use `tenant_id` default constant for forward compatibility without RLS overhead.

### 11.7 Object Storage Offload

| Column | Offload trigger |
|--------|-----------------|
| `integration_message.raw_payload` | &gt; 90 days → S3 URI in `payload_ref` |
| `order.channel_metadata` | Keep inline (smaller) |
| Export files | S3 only |

### 11.8 Capacity Reference (from Business Analysis)

| Metric | 3-year moderate estimate |
|--------|--------------------------|
| Orders | ~11M rows |
| Order lines | ~28M rows |
| Order events | ~110M rows (10 events/order) |
| Integration messages | ~15M rows |
| Total OLTP storage | 80–200 GB with indexes |

Partitioning recommended before **order_events** exceeds 50M rows.

---

## 12. Migration & Operations

### 12.1 Flyway Naming Convention

```text
V{version}__{schema}_{description}.sql

Examples:
V001__platform_init.sql
V010__order_create_tables.sql
V011__order_partition_setup.sql
V020__inventory_create_tables.sql
```

### 12.2 Zero-Downtime Considerations

| Change | Technique |
|--------|-----------|
| Add column | `ADD COLUMN` nullable → backfill → `SET NOT NULL` |
| Add partition | `CREATE TABLE ... PARTITION OF` — online |
| New index | `CREATE INDEX CONCURRENTLY` |
| Partition detach | Detach → archive — no lock on current writes |

### 12.3 Monitoring Queries

| Metric | Query pattern |
|--------|---------------|
| Outbox lag | `COUNT(*) FROM platform.outbox WHERE sent_at IS NULL` |
| Failed integrations | `COUNT(*) FROM integration.integration_message WHERE status='FAILED'` |
| Partition size | `pg_total_relation_size` per child |
| Table bloat | `pg_stat_user_tables` n_dead_tup |
| Lock waits | `pg_locks` + `pg_stat_activity` |

### 12.4 Backup Strategy

| Type | Frequency | RPO |
|------|-----------|-----|
| WAL continuous archiving | Continuous | &lt; 5 min |
| Base backup | Daily | 24h |
| Logical export (compliance) | Monthly | N/A |
| Partition detach | Quarterly | Archive tier |

---

## Appendix A — Status Enumerations (Reference)

### Order Status

`RECEIVED` → `CONFIRMING` → `CONFIRMED` → `ALLOCATED` → `SHIPPED` → `DELIVERED` → `CLOSED`  
Branches: `CANCELLED`, `ON_HOLD`

### Reservation Status

`ACTIVE` → `COMMITTED` | `RELEASED` | `EXPIRED`

### Integration Message Status

`RECEIVED` → `PROCESSING` → `PROCESSED` | `FAILED` → `ARCHIVED`

---

## Appendix B — Related Documents

- [MARKETPLACE_OMS_BUSINESS_ANALYSIS.md](./MARKETPLACE_OMS_BUSINESS_ANALYSIS.md)
- [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md)
- *Next:* Flyway migration scripts (V001+)
- *Next:* Domain model mapping (aggregate ↔ table)

---

## Appendix C — Open Decisions

1. **UUID v7 vs v4** — v7 recommended for insert locality; requires Java generator.
2. **Partition from day one vs Phase 1** — composite PK designed; physical partitions can wait.
3. **Single warehouse MVP** — `warehouse_id` nullable or default single row?
4. **`integration.sync_outbox` vs unified `platform.outbox`** — unified simpler; split if retry policies diverge.
5. **Tenant_id column now** — recommend default singleton value for future-proofing.
