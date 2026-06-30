# Marketplace Aggregator OMS — Order Import Pipeline Design

> **Status:** Pipeline design (pre-implementation)  
> **Basis:** [MARKETPLACE_OMS_ASYNC_PROCESSING_DESIGN.md](./MARKETPLACE_OMS_ASYNC_PROCESSING_DESIGN.md) · [MARKETPLACE_OMS_DATABASE_DESIGN.md](./MARKETPLACE_OMS_DATABASE_DESIGN.md) · [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md)  
> **Ingress:** `POST /api/v1/orders/import` (single) · `POST /api/v1/orders/import/batch` (bulk)

---

## Table of Contents

1. [Pipeline Overview](#1-pipeline-overview)
2. [Stage Map](#2-stage-map)
3. [Synchronous Stages (API Layer)](#3-synchronous-stages-api-layer)
4. [Asynchronous Stages (Message Layer)](#4-asynchronous-stages-message-layer)
5. [Batch Import Path](#5-batch-import-path)
6. [Status Tracking](#6-status-tracking)
7. [Logging](#7-logging)
8. [Metrics](#8-metrics)
9. [Multithreading Model](#9-multithreading-model)
10. [Batching Model](#10-batching-model)
11. [End-to-End Diagrams](#11-end-to-end-diagrams)
12. [Failure & Stage Boundaries](#12-failure--stage-boundaries)
13. [ADR Summary](#13-adr-summary)

---

## 1. Pipeline Overview

The Order Import Pipeline splits into **two execution zones**:

| Zone | Thread context | SLA target | Stages |
|------|----------------|------------|--------|
| **Zone A — Accept** | HTTP (virtual thread) | p95 &lt; 300 ms | Request validation → AuthN/Z → DTO validation → API duplicate check → persist ACCEPTED → outbox enqueue → 202 response |
| **Zone B — Process** | RabbitMQ consumer threads | p95 &lt; 30 s to COMPLETED | Consume → business validation → duplicate detection → mapping → persist order → saga → status COMPLETED |

**Design intent:** Zone A never performs SKU lookups, inventory checks, or multi-table writes beyond the acceptance record. Zone B owns all business correctness.

```text
  CLIENT                    ZONE A (sync)                    ZONE B (async)
    │                            │                                  │
    │  POST /orders/import       │                                  │
    ├───────────────────────────►│                                  │
    │                            │ 1. Request validation            │
    │                            │ 2. Authentication                │
    │                            │ 3. Authorization                 │
    │                            │ 4. DTO validation                │
    │                            │ 5. Duplicate detection (API)     │
    │                            │ 6. Persist + outbox              │
    │◄───────────────────────────┤ 7. Logging / metrics             │
    │  202 Accepted              │                                  │
    │                            │         outbox poller            │
    │                            ├──────── publish ────────────────►│
    │                            │                                  │ 8. Queue consumption
    │                            │                                  │ 9. Business validation
    │                            │                                  │ 10. Duplicate detection
    │                            │                                  │ 11. Mapping
    │                            │                                  │ 12. JDBC batch insert
    │                            │                                  │ 13. Saga + status
    │  GET /imports/{id}         │                                  │
    ├───────────────────────────►│◄─────────────────────────────────┤
    │  status: COMPLETED         │                                  │
```

---

## 2. Stage Map

| # | Stage | Zone | Sync/Async | Primary module |
|---|-------|------|------------|----------------|
| 1 | Request validation | A | Sync | `oms-platform` |
| 2 | Authentication | A | Sync | `oms-platform` |
| 3 | Authorization | A | Sync | `oms-platform` |
| 4 | DTO validation | A | Sync | `oms-integration` / API adapter |
| 5 | Duplicate detection (API) | A | Sync | `oms-integration` |
| 6 | Queue publishing | A→B | Async handoff | `oms-platform` (outbox) |
| 7 | Queue consumption | B | Async | `oms-integration` → `oms-order` |
| 8 | Business validation | B | Async | `oms-order`, `oms-catalog` |
| 9 | Duplicate detection (consumer) | B | Async | `oms-order`, `oms-integration` |
| 10 | Mapping | B | Async | `oms-integration` (ACL) |
| 11 | Batch processing | B | Async | `oms-integration` (batch path) |
| 12 | JDBC batch insert | B | Async | `oms-order` |
| 13 | Status tracking | A+B | Both | `oms-integration` |
| 14 | Logging | A+B | Both | `oms-platform` |
| 15 | Metrics | A+B | Both | `oms-platform` |

---

## 3. Synchronous Stages (API Layer)

### Stage 1 — Request Validation

**Purpose:** Reject malformed HTTP requests before any security or business logic runs.

| Check | Rule | HTTP on failure |
|-------|------|-----------------|
| HTTP method | `POST` only for import | `405` |
| `Content-Type` | `application/json` | `415` |
| Body size | ≤ 512 KB | `413` |
| Required headers | `Authorization`, `Idempotency-Key` | `400` |
| JSON parseable | Valid JSON object | `400` |
| API version | Path `/api/v1/...` | `404` if wrong version |

**What is NOT validated here:** SKU existence, prices, channel rules — deferred to Zone B.

**Why here:** Fail fast with zero DB cost; protects downstream from garbage bytes.

**Threading:** Runs on **HTTP virtual thread** (Tomcat). No additional threading.

**Component:** Servlet filter chain → `RequestValidationFilter` (platform module).

---

### Stage 2 — Authentication

**Purpose:** Prove **who** is calling the API.

| Mechanism | Import endpoints | Details |
|-----------|------------------|---------|
| **API Key** (MVP) | `POST /api/v1/orders/import` | `Authorization: Bearer {apiKey}` → hash → lookup `platform.api_client` |
| **JWT / OIDC** (ops) | `POST /ops/api/v1/...` | Future ops portal |
| **mTLS** (optional) | B2B partners | Gateway terminates TLS client cert |

**Flow:**

```text
1. Extract Bearer token
2. SHA-256 hash api key
3. SELECT FROM platform.api_client WHERE api_key_hash = ? AND is_active = true
4. Attach ApiClientContext { clientId, clientName, scopes } to request scope
5. On miss → 401 Unauthorized (no body leak)
```

**Why not in business module:** Authentication is a cross-cutting platform concern; same filter serves catalog, inventory APIs later.

**Threading:** HTTP virtual thread. `api_client` row cached in Redis (TTL 5 min) to avoid DB hit every request — cache read is synchronous on same thread.

**Security decisions:**

| Decision | Why |
|----------|-----|
| Store hash only | Raw key never persisted |
| Constant-time compare | Prevent timing attacks |
| No auth in consumer | Message already accepted; consumer trusts internal envelope + signed importId |

---

### Stage 3 — Authorization

**Purpose:** Prove the authenticated client **may** perform this action.

| Scope | Permits |
|-------|---------|
| `orders:import` | Single and batch import |
| `orders:import:channel:{code}` | Restrict to SHOPEE, WEBSITE, etc. |
| `orders:import:batch` | Batch endpoint only |

**Checks:**

```text
1. ApiClientContext.scopes contains required scope
2. If channel-scoped: payload.channel matches allowed channel
3. If marketplaceAccountId present: client allowed for that account (integration config table)
```

| Failure | HTTP |
|---------|------|
| Missing scope | `403 Forbidden` |
| Channel not permitted | `403` |
| Account not linked to client | `403` |

**Why separate from authentication:** A valid API key for "website" must not import Shopee orders. Principle of least privilege.

**Threading:** HTTP virtual thread, same request as auth (reads `ApiClientContext` from request attribute).

---

### Stage 4 — DTO Validation

**Purpose:** Validate **structure and types** of the import payload — syntactic correctness, not business truth.

**Input DTO:** `ImportOrderRequestDto` (inbound adapter)

| Field | Constraint |
|-------|------------|
| `channel` | Required, enum `SHOPEE \| LAZADA \| TIKTOK \| WEBSITE` |
| `externalOrderId` | Required, 1–128 chars, pattern per channel |
| `marketplaceAccountId` | Required unless `WEBSITE` |
| `currency` | ISO 4217, 3 chars |
| `lines` | Non-empty, max 100 lines |
| `lines[].skuCode` | Required |
| `lines[].quantity` | Integer &gt; 0 |
| `lines[].unitPrice` | Decimal string, scale ≤ 4 |
| `buyer.name` | Required, max 256 |
| `shippingAddress` | Required fields: line1, country |
| `payment.paidAmount` | Optional, non-negative |

**Validation engine:** Jakarta Bean Validation (`@Valid`) + custom class-level validators (e.g. `WebsiteOrderValidator`, `ShopeeOrderValidator` for channel-specific required fields).

| Failure type | HTTP | Response |
|--------------|------|----------|
| Field violation | `400 Bad Request` | `{ "code": "VALIDATION_ERROR", "fields": [...] }` |
| Channel-specific rule | `400` | `{ "code": "CHANNEL_VALIDATION_ERROR" }` |

**Why not business validation here:** DTO validation is CPU-only and deterministic. SKU lookup requires DB — belongs in Zone B to keep API fast.

**Threading:** HTTP virtual thread.

**Output:** Validated DTO + normalized value objects (e.g. `Money`, trimmed strings) passed to acceptance handler.

---

### Stage 5 — Duplicate Detection (API Layer)

**Purpose:** Idempotent HTTP semantics — safe client retries without duplicate imports.

**Three checks (in order):**

```text
┌─────────────────────────────────────────────────────────────┐
│ 5a. Idempotency-Key cache (Redis)                           │
│     KEY: idempotency:api:{clientId}:{Idempotency-Key}       │
│     HIT  → return cached 202 response (byte-identical)      │
├─────────────────────────────────────────────────────────────┤
│ 5b. Idempotency-Key DB                                      │
│     UNIQUE (channel, idempotency_key) on integration_message│
│     EXISTS → return cached response from DB                 │
├─────────────────────────────────────────────────────────────┤
│ 5c. Business key pre-check (optional fast path)             │
│     SELECT status FROM orders WHERE channel+external_id     │
│     EXISTS + CONFIRMED → 409 Conflict                       │
└─────────────────────────────────────────────────────────────┘
```

| Outcome | HTTP | Status set |
|---------|------|------------|
| New request | proceed | — |
| Same `Idempotency-Key` | `202` cached | `DUPLICATE` (on replay semantics) |
| Same business key, new idempotency key | `409` | — |

**Why API layer:** Clients retry on network timeout; must get same `importId`. Industry standard (Stripe, etc.).

**Why Redis + DB:** Redis for sub-ms replay; DB is authoritative if Redis evicts.

**Threading:** HTTP virtual thread. Redis `GET` synchronous. DB check single SELECT — same thread.

**What is NOT checked:** `messageId` consumer dedup — that is Zone B.

---

### Stage 6 — Queue Publishing (Acceptance + Outbox)

**Purpose:** Durably hand off work to Zone B without blocking on RabbitMQ availability.

**Sub-stages (single DB transaction on HTTP thread):**

```text
6a. Generate identifiers
    - importId (UUID v7)
    - correlationId (from X-Correlation-Id or new UUID v7)
    - orderKey = channel:accountId:externalOrderId

6b. INSERT integration.integration_message
    - status = ACCEPTED
    - raw_payload = serialised request JSON
    - idempotency_key, correlation_id, channel, external_reference

6c. INSERT platform.outbox
    - messageType = ImportOrderCommand.v1
    - payload = envelope with orderData
    - routing_key = import.order.accepted

6d. COMMIT transaction

6e. Cache idempotency response in Redis (TTL 72h)
    - { importId, statusUrl, correlationId, acceptedAt }

6f. Return HTTP 202
```

**Outbox poller (separate thread — see §9):**

```text
6g. SELECT unsent outbox FOR UPDATE SKIP LOCKED
6h. Publish to oms.ingest exchange
6i. Publisher confirm → UPDATE outbox.sent_at
```

**Why outbox not direct publish:**

| Direct publish | Outbox |
|----------------|--------|
| API fails if broker down | API succeeds; message delivered eventually |
| No audit trail of intent | Outbox row proves enqueue intent |
| Hard to replay | Replay from outbox + integration_message |

**Threading:**

| Sub-stage | Thread |
|-----------|--------|
| 6a–6f | HTTP virtual thread |
| 6g–6i | **Outbox poller** — scheduled executor (ShedLock, 1 active instance) |

**Batching:** Single row per import in MVP accept path. Outbox poller may batch-fetch 50 rows per poll cycle (see §10).

---

### Stage 13 (partial) — Status Tracking at Accept

| Field | Value |
|-------|-------|
| `integration_message.status` | `ACCEPTED` |
| `integration_message.received_at` | now() |
| `retry_count` | 0 |

**Status API:** `GET /api/v1/orders/imports/{importId}` reads this row.

---

### Stage 14 (partial) — Logging at Accept

| Log event | Level | Fields |
|-----------|-------|--------|
| `import.request.received` | INFO | correlationId, clientId, channel, externalOrderId |
| `import.request.accepted` | INFO | importId, orderKey, durationMs |
| `import.request.rejected` | WARN | reason, validation errors |
| `import.idempotency.hit` | DEBUG | idempotencyKey |

**MDC keys set at filter entry:** `correlationId`, `clientId`, `importId` (after generation).

---

### Stage 15 (partial) — Metrics at Accept

| Metric | Type | Labels |
|--------|------|--------|
| `oms_import_request_total` | Counter | channel, client, outcome=accepted\|rejected\|duplicate |
| `oms_import_accept_duration_seconds` | Histogram | channel |
| `oms_import_validation_errors_total` | Counter | field, channel |

---

## 4. Asynchronous Stages (Message Layer)

### Stage 7 — Queue Consumption

**Purpose:** Pull accepted import commands from RabbitMQ and route to processing shards.

**Two consumer hops:**

```text
Hop 1: oms.import.accepted queue
  - Consumer: ImportAcceptedDispatcher
  - Actions: deserialize envelope, consumer idempotency (messageId), update status → PROCESSING
  - Publish ProcessOrderCommand to oms.processing hash exchange (orderKey)
  - ACK after forward publish confirm (or same TX as status update)

Hop 2: oms.order.process-{shard} queue
  - Consumer: OrderImportProcessor (one pool per shard)
  - Actions: stages 8–12
  - ACK after full processing commit
```

**Prefetch:** 10 (process), 20 (accepted)

**Why two hops:** Separates cheap routing from expensive DB work; accepted queue can burst-absorb without blocking processors.

**Threading:** **RabbitMQ listener container threads** — dedicated pool, NOT HTTP virtual threads.

| Queue | Concurrency (initial) | Thread model |
|-------|----------------------|--------------|
| `oms.import.accepted` | 4–8 consumers | 1 thread per consumer |
| `oms.order.process-{0..N}` | 1 consumer per shard (MVP) | Serial per orderKey |

**Horizontal scale:** Add app replicas → more consumer instances compete on same queues (competing consumers pattern).

---

### Stage 8 — Business Validation

**Purpose:** Validate **business truth** — data can be well-formed but still invalid.

| Rule | Source | Failure |
|------|--------|---------|
| `marketplace_account` exists and active | `integration.marketplace_account` | REJECTED |
| Client authorised for account | `api_client_account` mapping | REJECTED |
| All `skuCode` resolve to active SKU | `catalog.sku` | REJECTED `SKU_NOT_FOUND` |
| Quantities within channel limits | Channel policy config | REJECTED |
| `total_amount` ≈ sum(lines) ± tolerance | Computed | REJECTED |
| Currency matches account region | Config | REJECTED |
| Order date not in future | Clock check | REJECTED |
| Channel-specific rules | `ShopeeOrderRules`, etc. | REJECTED |

**SKU resolution:** Batch lookup — single query `WHERE sku_code IN (...)` for all lines (see §10 batching).

**Why async not sync:** Requires joins across catalog + integration schemas; would push API p95 above 300 ms.

**Threading:** Rabbit listener thread (shard consumer). SKU lookup is blocking JDBC on same thread.

**On failure:**

| Type | Action |
|------|--------|
| Permanent | status → `REJECTED`, ACK, no retry |
| Transient (DB timeout) | nack → delay queue |

---

### Stage 9 — Duplicate Detection (Consumer Layer)

**Purpose:** Handle **at-least-once** message delivery and race conditions API layer cannot see.

**Checks (in order):**

```text
9a. messageId dedup
    INSERT platform.processed_event (event_id, consumer_name)
    ON CONFLICT → ACK skip (already processed)

9b. Redis processed:msg:{messageId} NX
    EXISTS → ACK skip

9c. integration_message.status
    PROCESSED | COMPLETED → ACK skip (DUPLICATE)

9d. Business key — order.orders UNIQUE
    (channel, marketplace_account_id, external_order_id)
    EXISTS → link order_id to import, status DUPLICATE, ACK

9e. Proceed with insert
```

**Why consumer layer again:** API and consumer are not atomic — two messages could pass API checks under race; DB unique constraint is final arbiter.

**Threading:** Same Rabbit listener thread as stage 8.

**Conflict handling:**

| DB result | Action |
|-----------|--------|
| Unique violation on insert | Treat as DUPLICATE, not error |
| Optimistic lock conflict | Retry (transient) |

---

### Stage 10 — Mapping

**Purpose:** Transform validated import DTO → canonical domain command (Anti-Corruption Layer).

```text
ImportOrderCommand (envelope)
        │
        ▼
OrderImportMapper (integration module)
        │
        ├── ChannelOrderTranslator (strategy per channel)
        │
        ▼
CreateOrderCommand (order module API)
  - OrderId (new UUID v7)
  - ChannelReference
  - BuyerSnapshot, ShippingAddress, PaymentSnapshot
  - List<OrderLineCommand> with resolved skuId
  - Monetary amounts as Money value objects
```

| Mapping concern | Decision |
|-----------------|----------|
| Channel metadata | Stored in `order.channel_metadata` JSONB — not in aggregate core |
| Line snapshots | `sku_code`, `product_name` denormalized on `order_line` |
| Missing listing map | Flag `unmapped_lines` in metadata; still import if SKU resolved |

**Why ACL in integration module:** Order domain never sees `ImportOrderRequestDto` or channel-specific field names.

**Threading:** Same listener thread; pure CPU mapping after DB reads from stage 8.

---

### Stage 12 — JDBC Batch Insert

**Purpose:** Persist order aggregate efficiently in one transaction.

**Tables written (single transaction):**

```text
BEGIN;
  INSERT INTO order.orders (...);
  INSERT INTO order.order_lines (...) × N;     -- batched
  INSERT INTO order.order_events (...);       -- OrderReceived
  INSERT INTO platform.outbox (...);          -- order.received.v1
  UPDATE integration.integration_message
    SET status = COMPLETED, order_id = ?, processed_at = now();
COMMIT;
```

**JDBC batch configuration:**

| Setting | Value | Why |
|---------|-------|-----|
| `hibernate.jdbc.batch_size` | 50 | Batch line inserts |
| `hibernate.order_inserts` | true | Group INSERTs |
| `reWriteBatchedInserts` | true (PG URL) | Multi-value INSERT |
| Lines per order | avg 2–3, max 100 | One batch usually sufficient per order |

**Insert order:**

1. `orders` (parent)
2. `order_lines` (batch all lines)
3. `order_events` (audit)
4. `outbox` (domain event)
5. `integration_message` update

**Why batch lines not orders:** Single import = one order. Batch JDBC applies to **lines within one order** and to **bulk import path** (§5).

**Threading:** Listener thread holds DB connection from pool for transaction duration.

**Post-insert (same or follow-up message):** Order confirmation saga — reserve inventory, confirm or cancel (may be separate consumer on `oms.order.events`).

---

### Stage 13 (complete) — Status Tracking (Full Lifecycle)

| Status | Set when | Visible to client |
|--------|----------|-------------------|
| `ACCEPTED` | API commit (stage 6) | Immediate in 202 |
| `PROCESSING` | Accepted consumer starts (stage 7) | Poll |
| `COMPLETED` | Order persisted + saga initiated successfully | Poll |
| `FAILED` | Transient error, retries exhausted | Poll + alert |
| `REJECTED` | Business validation permanent failure | Poll |
| `DUPLICATE` | Idempotent replay detected | Poll |

**Supplementary fields:**

| Field | Purpose |
|-------|---------|
| `order_id` | Set on COMPLETED |
| `error_message` | Set on FAILED/REJECTED |
| `error_code` | Machine-readable: `SKU_NOT_FOUND` |
| `retry_count` | Incremented on each consumer retry |
| `processing_started_at` | Latency measurement |
| `processed_at` | End-to-end duration |

**Status transition diagram:**

```mermaid
stateDiagram-v2
    [*] --> ACCEPTED: API commit
    ACCEPTED --> PROCESSING: consumer picks up
    PROCESSING --> COMPLETED: order persisted
    PROCESSING --> REJECTED: business validation fail
    PROCESSING --> FAILED: transient error max retries
    PROCESSING --> DUPLICATE: dedup hit
    ACCEPTED --> DUPLICATE: idempotency replay
    FAILED --> PROCESSING: manual replay
    COMPLETED --> [*]
    REJECTED --> [*]
    DUPLICATE --> [*]
```

---

### Stage 14 (complete) — Logging (Async)

| Log event | Level | When |
|-----------|-------|------|
| `import.message.consumed` | INFO | Stage 7 start |
| `import.business.validated` | DEBUG | Stage 8 pass |
| `import.business.rejected` | WARN | Stage 8 fail + reason |
| `import.duplicate.detected` | INFO | Stage 9 |
| `import.order.mapped` | DEBUG | Stage 10 |
| `import.order.persisted` | INFO | Stage 12 commit |
| `import.processing.failed` | ERROR | Exception + stack (sanitised) |
| `import.processing.retry` | WARN | Retry count |

**Correlation:** All logs inherit MDC `correlationId`, `importId`, `orderKey`, `messageId`, `shard`.

**Structured JSON** via Logback → centralized log stack.

---

### Stage 15 (complete) — Metrics (Async)

| Metric | Type | Labels |
|--------|------|--------|
| `oms_import_processing_duration_seconds` | Histogram | channel, outcome |
| `oms_import_consumer_lag_seconds` | Gauge | queue |
| `oms_import_business_rejection_total` | Counter | error_code, channel |
| `oms_import_duplicate_total` | Counter | layer=api\|consumer |
| `oms_import_jdbc_batch_size` | Histogram | table |
| `oms_import_saga_outcome_total` | Counter | outcome=confirmed\|cancelled |
| `oms_queue_messages_total` | Counter | queue, action=ack\|nack\|dlq |

---

## 5. Batch Import Path

### 5.1 When to Use

| Endpoint | Max rows | Use case |
|----------|----------|----------|
| `POST /api/v1/orders/import` | 1 | Real-time single order |
| `POST /api/v1/orders/import/batch` | 1,000 per request | Historical load, ERP sync |

### 5.2 Batch Pipeline Stages

Zone A (sync) for batch:

```text
1–4. Same: request, auth, DTO validation (batch wrapper DTO)
5.  Duplicate detection on batchId (Idempotency-Key = batch idempotency)
6a. INSERT staging.order_import_batch (status = LOADED)
6b. For each order in payload OR async offload:
    - Option A (≤ 50 orders): individual integration_message + outbox per order in loop TX
    - Option B (> 50 orders): COPY JSON rows to staging.order_import_row (UNLOGGED)
    Return 202 { batchId, statusUrl }
```

Zone B (async) for batch:

```text
BatchSplitterJob (scheduler) OR BatchAcceptedConsumer:
  - Read staging rows in chunks of 500
  - Validate each row (stage 8 rules) in parallel worker pool
  - Valid rows → JDBC batch insert orders (multi-order batch)
  - Invalid rows → staging row ERROR + continue
  - Update batch status: COMPLETED | PARTIAL | FAILED
```

### 5.3 Batch Stage 11 — Batch Processing

| Step | Description |
|------|-------------|
| **Split** | Chunk 500 rows from `staging.order_import_row` |
| **Validate** | Parallel validation (see threading §9) |
| **Group** | Group valid rows for JDBC batch |
| **Merge** | `INSERT INTO order.orders` multi-row + batched lines |
| **Event** | Single `BulkImportCompleted.v1` outbox event per chunk |

**Why staging schema:** UNLOGGED tables per database design — 2–5× faster than direct OLTP insert under load.

---

## 6. Status Tracking

### 6.1 Data Model

Primary: `integration.integration_message` (per order import)

Batch: `staging.order_import_batch` + aggregated counts

### 6.2 API Responses

**Single import poll:**

```json
{
  "importId": "uuid",
  "status": "COMPLETED",
  "orderId": "uuid",
  "externalOrderId": "240630ABCD",
  "channel": "SHOPEE",
  "acceptedAt": "...",
  "processedAt": "...",
  "errorCode": null,
  "errorMessage": null
}
```

**Batch poll:**

```json
{
  "batchId": "uuid",
  "status": "PARTIAL",
  "totalRows": 1000,
  "successCount": 980,
  "errorCount": 20,
  "errorsUrl": "/api/v1/orders/import/batch/{id}/errors"
}
```

### 6.3 Why Status in integration_message

| Alternative | Why rejected |
|-------------|--------------|
| Status only in Redis | Lost on eviction |
| Status only in queue | Not queryable by client |
| Separate import_request table | Duplicate of integration_message for MVP |

---

## 7. Logging

### 7.1 Pipeline-Wide Standards

| Standard | Implementation |
|----------|----------------|
| Correlation | `X-Correlation-Id` propagated HTTP → MDC → AMQP headers → consumer MDC |
| Structure | JSON logs, fixed field names |
| PII | Mask phone/email in INFO; full in DEBUG restricted role |
| Duration | `durationMs` on accept and process completion |

### 7.2 Log Propagation Through Queue

```text
HTTP Filter: MDC.put(correlationId)
  → outbox payload includes correlationId
  → AMQP header correlation-id
  → Consumer: restore MDC before processing
```

**Why:** End-to-end trace in log aggregator without distributed tracing MVP (tracing added later via same IDs).

---

## 8. Metrics

### 8.1 SLI / SLO Mapping

| SLI | Metric | SLO |
|-----|--------|-----|
| Accept latency | `oms_import_accept_duration_seconds` p95 | &lt; 300 ms |
| Processing latency | `oms_import_processing_duration_seconds` p95 | &lt; 30 s |
| Success rate | `accepted / (accepted + rejected + failed)` | &gt; 99.5% |
| Queue lag | `oms_import_consumer_lag_seconds` | &lt; 60 s |

### 8.2 Dashboards

| Dashboard panel | Metrics |
|-----------------|---------|
| Import throughput | `rate(oms_import_request_total)` by channel |
| Error breakdown | `oms_import_business_rejection_total` by error_code |
| Pipeline funnel | accepted → processing → completed |
| DLQ depth | from RabbitMQ exporter |

---

## 9. Multithreading Model

### 9.1 Thread Map

```mermaid
flowchart TB
    subgraph HTTP_Pool["HTTP — Virtual Threads"]
        T1[Request 1]
        T2[Request 2]
        T3[Request N]
    end

    subgraph Outbox["Outbox Poller — 1 thread ShedLock"]
        OB[Poll + Publish]
    end

    subgraph Accepted_Pool["oms.import.accepted — 4-8 threads"]
        A1[Consumer 1]
        A2[Consumer 2]
    end

    subgraph Shard_Pool["oms.order.process-0..N — 1 thread per shard"]
        S0[Shard 0]
        S1[Shard 1]
        SN[Shard N]
    end

    subgraph Batch_Pool["Batch validation — Worker pool"]
        B1[Worker 1]
        B2[Worker 2]
    end

    subgraph Event_Pool["oms.order.events — 2-4 threads"]
        E1[Event consumer]
    end

    HTTP_Pool --> Outbox
    Outbox --> Accepted_Pool
    Accepted_Pool --> Shard_Pool
    Batch_Pool -.->|bulk only| Shard_Pool
    Shard_Pool --> Event_Pool
```

### 9.2 Where Multithreading Happens

| Location | Thread type | Parallelism | Why |
|----------|-------------|-------------|-----|
| **REST API accept** | Virtual threads | Many concurrent HTTP requests | I/O bound (Redis, DB accept TX); cheap concurrency |
| **Outbox poller** | Scheduled (1 active) | 1 (ShedLock) | Prevent duplicate publish |
| **Accepted queue consumers** | Rabbit listener | 4–8 | Parallel dispatch to shards |
| **Process shard consumers** | Rabbit listener | N shards × 1 consumer | Parallel **across orders**; serial **within orderKey** |
| **Batch validation** | `batchTaskExecutor` | core=4, max=8 | CPU + DB read parallel per chunk |
| **Saga / event consumers** | Rabbit listener | 2–4 | Decoupled from import path |
| **Reconciliation jobs** | Scheduler | 1 (ShedLock) | Background |

### 9.3 Where Multithreading Does NOT Happen

| Location | Why single-threaded / serial |
|----------|------------------------------|
| Single order JDBC insert TX | ACID — one transaction per order in realtime path |
| Per-orderKey shard processing | Ordering guarantee |
| Outbox poller | Idempotent publish ordering per row |
| Optimistic lock retry on same SKU | Redis lock serialises hot SKU |

### 9.4 Java 21 Virtual Threads — Why HTTP Only

| Workload | Virtual threads? | Reason |
|----------|------------------|--------|
| HTTP accept | **Yes** | Blocking Redis/JPA OK; millions of cheap threads |
| Rabbit consumers | **No** | Fixed listener pools give predictable backpressure |
| Batch worker pool | **No** | Bounded pool prevents DB connection exhaustion |

---

## 10. Batching Model

### 10.1 Where Batching Happens

| Stage | Batch what | Batch size | Why |
|-------|------------|------------|-----|
| **Outbox poller** | Outbox rows fetch | 50 | Reduce DB round trips |
| **Outbox poller** | Rabbit publish | 1 msg per row | Confirm per message for reliability |
| **SKU lookup (stage 8)** | `sku_code IN (...)` | All lines in order (≤100) | One query not N |
| **JDBC insert lines (stage 12)** | `order_lines` INSERT | All lines per order | `addBatch()` + flush |
| **Bulk import merge** | `orders` + `order_lines` | 500 orders per chunk | Throughput for historical load |
| **Staging COPY** | `order_import_row` | Full file | PostgreSQL COPY fastest |
| **Metrics scrape** | — | — | Prometheus pull; not app batch |

### 10.2 Where Batching Does NOT Happen

| Stage | Why no batch |
|-------|--------------|
| **API accept (single import)** | One order per request; batching adds latency |
| **Idempotency check** | Single key per request |
| **Auth lookup** | Single client per request |
| **Duplicate detection** | Must be per import for correctness |
| **Per-order saga** | Inventory reservation is per-order transactional |

### 10.3 JDBC Batch Insert — Detail

**Realtime path (1 order):**

```text
PreparedStatement orderInsert → execute (1 row)
PreparedStatement lineInsert  → addBatch() × lineCount → executeBatch()
PreparedStatement eventInsert → execute (1 row)
```

**Bulk path (500 orders):**

```text
FOR each order in chunk:
  addBatch(order header)
executeBatch() headers

FOR each order lines group:
  addBatch(lines)
executeBatch() lines
```

**PostgreSQL URL:** `jdbc:postgresql://...?reWriteBatchedInserts=true` merges into multi-value INSERT.

**Connection hold time:** Bulk chunks use dedicated `oms_batch` DB role; shorter TX per chunk (5k rows max) to avoid long locks.

### 10.4 Batch vs Parallelism Interaction

```text
Bulk file 10,000 orders
  → COPY to staging (single-threaded, fast)
  → Split 20 chunks of 500
  → 4 parallel workers validate (multithreading)
  → Each worker JDBC batch inserts 500 orders (batching)
  → Sequential chunks if single warehouse hot SKU (optional throttle)
```

---

## 11. End-to-End Diagrams

### 11.1 Single Import — Full Pipeline

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant F as Filters
    participant API as ImportController
    participant DB as PostgreSQL
    participant R as Redis
    participant OB as Outbox Poller
    participant Q as RabbitMQ
    participant ACC as Accepted Consumer
    participant PROC as Process Consumer
    participant CAT as Catalog

    C->>F: POST /orders/import
    F->>F: Request validation
    F->>F: Authentication
    F->>F: Authorization
    F->>API: DTO validation
    API->>R: Idempotency check
    API->>DB: INSERT ACCEPTED + outbox
    API->>R: Cache 202 response
    API-->>C: 202 Accepted

  Note over OB,Q: Async boundary

    OB->>DB: Poll outbox
    OB->>Q: Publish ImportOrderCommand
    Q->>ACC: Consume
    ACC->>DB: status PROCESSING
    ACC->>Q: Forward to shard
    Q->>PROC: Consume
    PROC->>CAT: Batch SKU lookup
    PROC->>PROC: Business validation
    PROC->>PROC: Duplicate check
    PROC->>PROC: Map to domain
    PROC->>DB: JDBC batch insert order+lines
    PROC->>DB: status COMPLETED
    PROC->>Q: ACK
```

### 11.2 Stage Latency Budget (Single Import)

| Stage | Target p95 |
|-------|------------|
| 1–3 Request + Auth | 20 ms |
| 4 DTO validation | 10 ms |
| 5 Duplicate (Redis) | 5 ms |
| 6 DB accept + outbox | 50 ms |
| **Zone A total** | **&lt; 100 ms** (buffer to 300 ms) |
| 6g–6i Outbox publish | 2 s (async, not client-visible) |
| 7 Queue wait | 5 s |
| 8–10 Validate + map | 500 ms |
| 12 JDBC insert | 100 ms |
| Saga | 5–20 s |
| **Zone B total** | **&lt; 30 s** |

---

## 12. Failure & Stage Boundaries

| Stage fails | Client sees | Recovery |
|-------------|-------------|----------|
| 1–4 (sync) | 4xx immediately | Client fixes request |
| 5 duplicate | 202 cached | None |
| 6 DB fail | 503 | Client retry same Idempotency-Key |
| 6 broker down | 202 (outbox pending) | Outbox poller auto |
| 8 business | Poll → REJECTED | Fix data, new import |
| 9 duplicate | Poll → DUPLICATE | None |
| 12 DB transient | Poll → FAILED → retry | Auto delay queue |
| 12 max retry | Poll → FAILED | Ops replay |

**Poison message:** After 4 retries → DLQ; import status `FAILED`; alert fires.

---

## 13. ADR Summary

| ID | Decision | Rationale |
|----|----------|-----------|
| ADR-PIP-001 | Split sync accept vs async process | API SLA + reliability |
| ADR-PIP-002 | Business validation only in consumer | Keep accept path fast |
| ADR-PIP-003 | Duplicate detection at API and consumer | Idempotent HTTP + at-least-once messaging |
| ADR-PIP-004 | ACL mapping in integration module | Protect order domain |
| ADR-PIP-005 | JDBC batch for lines, not accept | Batch where rows share TX |
| ADR-PIP-006 | Virtual threads HTTP only | Predictable consumer backpressure |
| ADR-PIP-007 | 1 consumer per shard (MVP) | Per-order ordering |
| ADR-PIP-008 | Bulk path via staging COPY | Historical import throughput |
| ADR-PIP-009 | Status in integration_message | Single query for poll API |
| ADR-PIP-010 | MDC correlation through AMQP headers | Observable pipeline |

---

## Appendix A — Component Ownership

| Component | Module |
|-----------|--------|
| `RequestValidationFilter` | oms-platform |
| `ApiKeyAuthFilter` | oms-platform |
| `ScopeAuthorizationManager` | oms-platform |
| `ImportOrderController` | oms-integration |
| `ImportOrderRequestDto` + validators | oms-integration |
| `ImportAcceptanceService` | oms-integration |
| `OutboxPoller` | oms-platform |
| `ImportAcceptedDispatcher` | oms-integration |
| `OrderImportProcessor` | oms-order |
| `OrderImportMapper` / ACL | oms-integration |
| `OrderPersistenceAdapter` | oms-order |
| `ImportStatusQueryService` | oms-integration |
| `BatchImportService` | oms-integration |

---

## Appendix B — Related Documents

- [MARKETPLACE_OMS_ASYNC_PROCESSING_DESIGN.md](./MARKETPLACE_OMS_ASYNC_PROCESSING_DESIGN.md)
- [MARKETPLACE_OMS_DATABASE_DESIGN.md](./MARKETPLACE_OMS_DATABASE_DESIGN.md)
- *Next:* OpenAPI spec for import endpoints
- *Next:* Implementation slice — Zone A only

---

## Appendix C — Open Decisions

1. **COMPLETED status** — after order RECEIVED or after CONFIRMED saga? (Recommend CONFIRMED.)
2. **Batch API max rows** — 1,000 vs 5,000 per request.
3. **Parallel batch validation pool size** — default 4 vs 8.
4. **Accepted consumer: update PROCESSING** — in hop 1 or hop 2? (Recommend hop 1.)
