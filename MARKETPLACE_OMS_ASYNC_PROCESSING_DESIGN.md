# Marketplace Aggregator OMS — Asynchronous Processing Design

> **Status:** Messaging design (pre-implementation)  
> **Broker:** RabbitMQ 3.12+  
> **Basis:** [MARKETPLACE_OMS_BUSINESS_ANALYSIS.md](./MARKETPLACE_OMS_BUSINESS_ANALYSIS.md) · [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md) · [MARKETPLACE_OMS_DATABASE_DESIGN.md](./MARKETPLACE_OMS_DATABASE_DESIGN.md)  
> **Primary ingress:** REST API (orders accepted synchronously, processed asynchronously)

---

## Table of Contents

1. [Goals & Constraints](#1-goals--constraints)
2. [Processing Model Overview](#2-processing-model-overview)
3. [Exchange Topology](#3-exchange-topology)
4. [Queues](#4-queues)
5. [Routing Keys](#5-routing-keys)
6. [Dead Letter Queues](#6-dead-letter-queues)
7. [Retry Strategy](#7-retry-strategy)
8. [Acknowledgement Strategy](#8-acknowledgement-strategy)
9. [Message Payload](#9-message-payload)
10. [Idempotency](#10-idempotency)
11. [Ordering Guarantee](#11-ordering-guarantee)
12. [Failure Recovery](#12-failure-recovery)
13. [End-to-End Flows](#13-end-to-end-flows)
14. [Operational Concerns](#14-operational-concerns)
15. [ADR Summary](#15-adr-summary)

---

## 1. Goals & Constraints

### 1.1 Business Goals

| Goal | How async design supports it |
|------|------------------------------|
| REST API returns immediately | API only validates, persists acceptance record, enqueues work |
| No lost orders | DB acceptance record + transactional outbox before HTTP 202 |
| Handle import bursts | Queue absorbs spikes; workers scale horizontally |
| Idempotent imports | Client key + natural business key dedup at API and consumer |
| Traceability | `importId`, `correlationId` on every message and DB row |
| Future microservices | Same exchanges/queues survive module extraction |

### 1.2 Non-Goals (MVP)

| Non-goal | Reason |
|----------|--------|
| Exactly-once delivery end-to-end | Impossible with at-least-once brokers; achieve **effective exactly-once** via idempotent consumers |
| Global FIFO across all orders | Unnecessary; limits throughput |
| Synchronous inventory confirmation in API | Website/channel may need 202 + poll; saga runs async |

### 1.3 Design Principles

| Principle | Decision |
|-----------|----------|
| **Accept before process** | HTTP 202 only after durable `ACCEPTED` row committed |
| **Commands vs events separated** | Ingest **commands** use direct/hash exchanges; domain **events** use topic exchange |
| **Outbox for publish reliability** | Never publish to RabbitMQ inside HTTP thread without outbox backup |
| **Manual consumer ack** | Ack only after DB commit of processing step |
| **Fail safe to DLQ** | Poison messages never block queue indefinitely |
| **Per-order serialization** | Same `orderKey` always routes to same queue shard |

---

## 2. Processing Model Overview

The REST import path is a **three-layer pipeline**:

```text
┌─────────────────────────────────────────────────────────────────────────┐
│ LAYER 1 — SYNCHRONOUS (REST API thread, target < 300ms p95)             │
│   Validate → Idempotency check → Persist ACCEPTED → Enqueue (outbox)    │
│   Response: 202 Accepted + importId + statusUrl                         │
└─────────────────────────────────────────────────────────────────────────┘
                                    │
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│ LAYER 2 — ASYNC INGEST (command consumers)                            │
│   Normalize → Create order (RECEIVED) → Start confirmation saga         │
└─────────────────────────────────────────────────────────────────────────┘
                                    │
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│ LAYER 3 — ASYNC DOMAIN (event consumers via topic exchange)             │
│   Inventory reserve → Order confirm/cancel → Fulfillment → Integrations │
└─────────────────────────────────────────────────────────────────────────┘
```

### 2.1 Why Three Layers?

| Layer | Why separate |
|-------|--------------|
| **Layer 1 sync** | Caller needs fast, deterministic HTTP contract; minimal work |
| **Layer 2 commands** | Heavy validation, SKU mapping, DB writes — must not block HTTP |
| **Layer 3 events** | Multiple subscribers (inventory, fulfillment, analytics, ERP) — pub/sub decoupling |

**Alternative rejected:** Single queue does everything — simpler but couples ingest rate to downstream failures and prevents independent scaling of integration workers.

### 2.2 Import Status State Machine (API-visible)

```text
ACCEPTED → PROCESSING → COMPLETED
                    ↘ FAILED (retryable)
                    ↘ REJECTED (permanent validation failure)
                    ↘ DUPLICATE (idempotent replay)
```

Stored in `integration.integration_message.status` (or dedicated `import_request` view).

---

## 3. Exchange Topology

### 3.1 Exchange Inventory

| Exchange | Type | Durable | Purpose |
|----------|------|---------|---------|
| `oms.ingest` | **direct** | yes | Ingest **commands** from REST (and future webhook adapter) |
| `oms.ingest.delay` | **direct** | yes | Retry delay queues (TTL-based republish) |
| `oms.processing` | **consistent hash** | yes | Per-order shard routing for processing commands |
| `oms.events` | **topic** | yes | Domain **events** after outbox publish |
| `oms.dlx` | **direct** | yes | Dead letter routing |
| `oms.dlx.retry` | **direct** | yes | Optional: classify DLQ by source queue |

### 3.2 Topology Diagram

```mermaid
flowchart TB
    subgraph Producers
        API[REST API + Outbox Poller]
        OB[Domain Outbox Poller]
    end

    subgraph Command_Plane
        EX_ING[oms.ingest DIRECT]
        EX_HASH[oms.processing CONSISTENT HASH]
        EX_DELAY[oms.ingest.delay DIRECT]
    end

    subgraph Event_Plane
        EX_EVT[oms.events TOPIC]
    end

    subgraph DLX_Plane
        EX_DLX[oms.dlx DIRECT]
    end

    subgraph Queues
        Q_ACC[oms.import.accepted]
        Q_PROC_0[oms.order.process-0]
        Q_PROC_1[oms.order.process-1]
        Q_PROC_N[oms.order.process-N]
        Q_RETRY[oms.import.retry.5s]
        Q_ORD_EVT[oms.order.events]
        Q_INV_EVT[oms.inventory.events]
        Q_INT_OUT[oms.integration.outbound]
        Q_ANA[oms.analytics.projection]
        DLQ_IMP[oms.dlq.import]
        DLQ_PROC[oms.dlq.processing]
        DLQ_EVT[oms.dlq.events]
    end

    API --> EX_ING
    EX_ING --> Q_ACC
    Q_ACC --> EX_HASH
    EX_HASH --> Q_PROC_0 & Q_PROC_1 & Q_PROC_N

    Q_ACC & Q_PROC_0 & Q_PROC_1 -.->|max retries| EX_DLX
    EX_DLX --> DLQ_IMP & DLQ_PROC

    Q_ACC & Q_PROC_0 -.->|transient fail| EX_DELAY
    EX_DELAY --> Q_RETRY
    Q_RETRY -->|TTL expire| EX_ING

    OB --> EX_EVT
    EX_EVT --> Q_ORD_EVT & Q_INV_EVT & Q_INT_OUT & Q_ANA
    Q_ORD_EVT & Q_INV_EVT -.->|poison| EX_DLX --> DLQ_EVT
```

### 3.3 Why These Exchange Types?

| Type | Used for | Rationale |
|------|----------|-----------|
| **direct** | `oms.ingest` | One routing key → one queue (`import.accepted`); simple command routing |
| **consistent hash** | `oms.processing` | `orderKey` hashes to fixed shard → **ordering per order** without single queue bottleneck |
| **topic** | `oms.events` | Multiple consumers subscribe to `order.*`, `inventory.*` with pattern bindings |
| **direct** | `oms.dlx` | Deterministic DLQ routing per source queue |

**Alternative rejected:** Topic exchange for ingest commands — routing key patterns add complexity without pub/sub need at ingest stage.

---

## 4. Queues

### 4.1 Command Plane Queues

| Queue | Bound to | Consumers | Prefetch | Concurrency | Purpose |
|-------|----------|-----------|----------|-------------|---------|
| `oms.import.accepted` | `oms.ingest` | Import dispatcher | 20 | 4–8 | Fast fan-out: validate envelope, route to processing shards |
| `oms.order.process-0` | `oms.processing` | Order processor | 10 | 2–4 | Process import shard 0 |
| `oms.order.process-1` | `oms.processing` | Order processor | 10 | 2–4 | Shard 1 |
| `oms.order.process-N` | `oms.processing` | Order processor | 10 | 2–4 | Scale N = 4 initially (4 shards) |
| `oms.import.retry.5s` | `oms.ingest.delay` | none (TTL) | — | — | 5s delay before retry |
| `oms.import.retry.30s` | `oms.ingest.delay` | none (TTL) | — | — | 30s delay (2nd retry) |
| `oms.import.retry.300s` | `oms.ingest.delay` | none (TTL) | — | — | 5min delay (3rd retry) |

**Initial shard count:** `N = 4` — revisited when single-shard lag exceeds SLA.

### 4.2 Event Plane Queues

| Queue | Binding (`oms.events`) | Consumer | Prefetch | Concurrency |
|-------|------------------------|----------|----------|-------------|
| `oms.order.events` | `order.*` | order, fulfillment | 10 | 2–4 |
| `oms.inventory.events` | `inventory.*` | inventory, integration | 10 | 2–4 |
| `oms.fulfillment.events` | `fulfillment.*` | fulfillment | 10 | 2–4 |
| `oms.integration.outbound` | `integration.*` | marketplace + ERP adapters | 5 | 2–8 |
| `oms.analytics.projection` | `order.*`, `inventory.*`, `fulfillment.*` | analytics | 20 | 2–4 |

### 4.3 Queue Arguments (All Work Queues)

| Argument | Value | Why |
|----------|-------|-----|
| `x-queue-type` | `quorum` (production) | HA, data safety across cluster nodes |
| `x-dead-letter-exchange` | `oms.dlx` | Failed messages never disappear |
| `x-dead-letter-routing-key` | `dlq.{source-queue-name}` | Routes to correct DLQ |
| `x-delivery-limit` | `4` (optional, RabbitMQ 3.11+) | Built-in retry cap before DLQ — complements delay retry |
| `x-message-ttl` | **not set** | Orders must never expire in main queues |

**MVP / dev:** classic durable queues acceptable; switch to quorum before production HA.

### 4.4 Why Two Command Stages (`accepted` → `process-N`)?

| Stage | Responsibility | Scaling |
|-------|----------------|---------|
| `oms.import.accepted` | Lightweight: dedup check, assign shard, forward | High throughput, stateless |
| `oms.order.process-N` | Heavy: SKU map, DB writes, saga start | Scale shards independently |

**Alternative rejected:** Single `oms.order.import` queue — hash routing on consume requires competing consumers which **breaks per-order ordering**.

---

## 5. Routing Keys

### 5.1 Command Routing Keys (`oms.ingest` — direct)

| Routing Key | Target Queue | Producer |
|-------------|--------------|----------|
| `import.order.accepted` | `oms.import.accepted` | Outbox poller (from REST accept) |
| `import.order.retry` | `oms.import.retry.5s` | Retry publisher on transient failure |

### 5.2 Processing Shard Keys (`oms.processing` — consistent hash)

| Routing Key | Hash input | Target |
|-------------|------------|--------|
| `{orderKey}` | `SHA256(channel + ':' + externalOrderId)` | One of `oms.order.process-0..N` |

**`orderKey` format:** `SHOPEE:shop123:240630ABCD` or `WEBSITE:client-1:ORD-2026-001`

**Why include shop/account in key:** Same external ID could theoretically collide across seller accounts.

### 5.3 Domain Event Routing Keys (`oms.events` — topic)

| Routing Key | Published when | Subscribers |
|-------------|----------------|-------------|
| `order.received.v1` | Order row created | analytics |
| `order.confirmed.v1` | Saga success | fulfillment, analytics, integration |
| `order.cancelled.v1` | Saga compensation | inventory, integration, analytics |
| `order.shipped.v1` | Shipment recorded | integration, downstream |
| `inventory.reserved.v1` | Stock reserved | analytics |
| `inventory.released.v1` | Reservation released | integration (stock publish) |
| `inventory.stock-changed.v1` | ATP changed | integration-marketplace |
| `integration.stock-publish.v1` | Command to push stock | integration outbound |
| `integration.status-sync.v1` | Command to push order status | integration outbound |
| `import.completed.v1` | Import finished | analytics, notification |
| `import.failed.v1` | Import permanently failed | notification, ops alert |

**Version suffix (`.v1`):** Allows parallel old/new consumers during schema migration.

### 5.4 DLX Routing Keys (`oms.dlx` — direct)

| Routing Key | Target DLQ |
|-------------|------------|
| `dlq.oms.import.accepted` | `oms.dlq.import.accepted` |
| `dlq.oms.order.process` | `oms.dlq.order.process` (shared for all shards) |
| `dlq.oms.order.events` | `oms.dlq.order.events` |
| `dlq.oms.inventory.events` | `oms.dlq.inventory.events` |
| `dlq.oms.integration.outbound` | `oms.dlq.integration.outbound` |

---

## 6. Dead Letter Queues

### 6.1 DLQ Design Principles

| Principle | Implementation |
|-----------|----------------|
| **Never lose messages** | DLQ is durable quorum queue |
| **Preserve context** | Original exchange, routing key, headers, `x-death` retained |
| **Human actionable** | Ops portal shows DLQ depth, message preview, replay button |
| **No auto-consume from DLQ** | Manual or supervised replay only — prevents poison loops |

### 6.2 DLQ Inventory

| DLQ | Source | Typical failure cause |
|-----|--------|----------------------|
| `oms.dlq.import.accepted` | `oms.import.accepted` | Malformed envelope, deserialisation |
| `oms.dlq.order.process` | `oms.order.process-*` | Unmapped SKU (permanent), DB constraint |
| `oms.dlq.order.events` | `oms.order.events` | Downstream handler bug |
| `oms.dlq.inventory.events` | `oms.inventory.events` | Reservation logic error |
| `oms.dlq.integration.outbound` | `oms.integration.outbound` | Marketplace API 4xx after retries |

### 6.3 DLQ Message Headers (Preserved)

| Header | Purpose |
|--------|---------|
| `x-death` | Retry count, reason, original queue |
| `x-first-death-queue` | Trace origin |
| `x-import-id` | Link to API import record |
| `x-correlation-id` | Distributed trace |
| `x-failure-reason` | Application-set: `SKU_NOT_FOUND`, `DB_TIMEOUT` |
| `x-failure-permanent` | `true` → skip auto-retry on replay |

### 6.4 Alerting Thresholds

| DLQ | Warning | Critical |
|-----|---------|----------|
| Any DLQ depth | > 10 messages | > 100 messages |
| `oms.dlq.order.process` | > 5 in 5 min | Any message with `ORDER_CONFIRMED` partial state |

---

## 7. Retry Strategy

### 7.1 Failure Classification

| Class | Examples | Action |
|-------|----------|--------|
| **Transient** | DB connection timeout, marketplace 503, Redis unavailable | Delay retry → requeue |
| **Permanent** | Invalid SKU, schema violation, duplicate business key conflict | No retry → DLQ + `REJECTED` status |
| **Partial** | Order created, inventory failed | Saga compensation → `CANCELLED` not retry whole import |

### 7.2 Retry Flow (Delay Queue Pattern)

```mermaid
sequenceDiagram
    participant Q as process queue
    participant C as Consumer
    participant D as oms.ingest.delay
    participant I as oms.ingest

    Q->>C: deliver message
    C->>C: process fails (transient)
    C->>C: nack(requeue=false)
    C->>D: publish to retry.5s (retryCount=1)
    Note over D: TTL 5000ms, DLX=oms.ingest
    D->>I: expire → import.order.accepted
    I->>Q: redeliver
```

### 7.3 Retry Schedule

| Attempt | Delay | Routing key target |
|---------|-------|-------------------|
| 1 (initial) | — | direct process |
| 2 | 5 seconds | `oms.import.retry.5s` |
| 3 | 30 seconds | `oms.import.retry.30s` |
| 4 | 5 minutes | `oms.import.retry.300s` |
| 5+ | — | **DLQ** (no more auto-retry) |

**Max attempts:** 4 processing tries — balances recovery vs poison message delay.

### 7.4 Why Delay Queues (Not `requeue=true`)?

| Approach | Problem |
|----------|---------|
| `basic.nack(requeue=true)` | Head-of-line blocking — message returns to front, stalls queue |
| In-thread sleep retry | Blocks consumer, reduces throughput |
| **TTL delay queues** | Message waits aside; main queue continues; industry standard pattern |

### 7.5 Retry Counter

Stored in message header `x-retry-count` (application-managed, incremented on each retry publish).

**Backup:** Inspect `x-death` array count from RabbitMQ.

### 7.6 Saga-Specific Retry

| Step | Retry policy |
|------|--------------|
| Create order | Standard import retry |
| Reserve inventory | 3 fast retries with Redis lock jitter; then `OrderCancelled` compensation |
| Publish to marketplace | Separate `integration.outbound` retry — does not block import completion |

**Why:** Import API status `COMPLETED` means order persisted and saga initiated — not that marketplace sync finished (eventual consistency).

---

## 8. Acknowledgement Strategy

### 8.1 Publisher Acknowledgement (API → Broker)

| Step | Ack mechanism |
|------|---------------|
| REST handler commits DB | Transaction commits `integration_message` + `platform.outbox` |
| Outbox poller publishes | **Publisher confirms** (`confirm.select`) |
| Broker ACK to publisher | Outbox row `sent_at` updated |
| Broker NACK / timeout | Outbox row retried by poller — message not lost |

**Why not publish directly from REST thread:** If RabbitMQ is down, API would fail or lose message. Outbox ensures **202 means durable** regardless of broker state.

### 8.2 Consumer Acknowledgement

| Setting | Value | Rationale |
|---------|-------|-----------|
| `acknowledge-mode` | **MANUAL** | Auto-ack loses message on crash mid-processing |
| Ack timing | After DB `COMMIT` of current step | Message never acked before durable state |
| `prefetch` | 10 (process), 20 (accepted) | Limits in-flight unacked per consumer |

### 8.3 Decision Matrix

| Outcome | Action | Import status |
|---------|--------|---------------|
| Success | `basic.ack` | `COMPLETED` |
| Transient failure | `basic.nack(requeue=false)` + publish to delay queue | `PROCESSING` (retry) |
| Permanent failure | `basic.nack(requeue=false)` → DLX | `REJECTED` or `FAILED` |
| Duplicate detected | `basic.ack` (no-op) | `DUPLICATE` |
| Partial saga failure | `basic.ack` after compensation complete | `COMPLETED` with order `CANCELLED` |

### 8.4 Why `nack(requeue=false)` Always?

`requeue=true` puts message back at queue head → blocks subsequent messages on same queue (especially harmful for hash shards processing unrelated orders behind a failing message).

**Correct pattern:** nack without requeue → explicitly publish to delay or DLX.

### 8.5 Multi-Instance Safety

| Concern | Mitigation |
|---------|------------|
| Same message to two consumers | Prefetch + manual ack; only one gets unacked copy |
| Two instances process same import | Idempotency key + DB unique constraint |
| Outbox double publish | Outbox poller uses `FOR UPDATE SKIP LOCKED` |

---

## 9. Message Payload

### 9.1 Envelope (All Messages)

Every RabbitMQ message body is a JSON **envelope** — never raw domain object alone.

```json
{
  "messageId": "01932a1c-8f4e-7000-a000-000000000001",
  "messageType": "ImportOrderCommand.v1",
  "occurredAt": "2026-06-30T10:15:30.123Z",
  "correlationId": "01932a1c-8f4e-7000-b000-000000000002",
  "causationId": null,
  "producer": "oms-api",
  "orderKey": "SHOPEE:shop-sg-01:240630ABCD",
  "importId": "01932a1c-8f4e-7000-c000-000000000003",
  "retryCount": 0,
  "payload": { }
}
```

| Field | Purpose |
|-------|---------|
| `messageId` | Unique per publish; idempotency at consumer |
| `messageType` | Deserialiser routing; versioned |
| `correlationId` | End-to-end trace (API → DB → all messages) |
| `causationId` | Parent `messageId` for event chains |
| `orderKey` | Consistent-hash routing input |
| `importId` | FK to `integration.integration_message.id` |
| `retryCount` | Application retry tracking |

### 9.2 `ImportOrderCommand.v1` Payload

Published when REST API accepts an import.

```json
{
  "channel": "SHOPEE",
  "marketplaceAccountId": "uuid",
  "externalOrderId": "240630ABCD",
  "idempotencyKey": "client-supplied-or-derived",
  "source": "REST_API",
  "apiClientId": "uuid",
  "receivedAt": "2026-06-30T10:15:30.000Z",
  "orderData": {
    "currency": "SGD",
    "lines": [
      {
        "skuCode": "SKU-001",
        "quantity": 2,
        "unitPrice": "29.9900",
        "channelLineId": "line-1"
      }
    ],
    "buyer": {
      "name": "Jane Doe",
      "phone": "+6591234567",
      "email": "jane@example.com"
    },
    "shippingAddress": {
      "line1": "123 Orchard Rd",
      "city": "Singapore",
      "postalCode": "238858",
      "country": "SG"
    },
    "payment": {
      "method": "MARKETPLACE",
      "paidAmount": "59.9800"
    }
  },
  "metadata": {
    "clientVersion": "1.0",
    "originalPayloadRef": null
  }
}
```

**Why full order in command:** Consumer is autonomous; no second DB read of blob required for happy path. Raw JSON also stored in `integration_message.raw_payload` for replay.

### 9.3 `ProcessOrderCommand.v1` Payload

Published by accepted dispatcher to hash exchange (may be embedded in forward or separate message).

```json
{
  "importId": "uuid",
  "orderKey": "SHOPEE:shop-sg-01:240630ABCD",
  "channel": "SHOPEE",
  "externalOrderId": "240630ABCD",
  "processingStep": "CREATE_AND_CONFIRM",
  "orderData": { }
}
```

### 9.4 Domain Event Payload Example (`order.confirmed.v1`)

```json
{
  "orderId": "uuid",
  "orderCreatedAt": "2026-06-30T10:15:31.000Z",
  "channel": "SHOPEE",
  "externalOrderId": "240630ABCD",
  "status": "CONFIRMED",
  "totalAmount": "59.9800",
  "currency": "SGD",
  "lineCount": 1,
  "importId": "uuid"
}
```

### 9.5 Message Properties (AMQP Headers)

| Header | Type | Set by |
|--------|------|--------|
| `content-type` | `application/json` | Publisher |
| `content-encoding` | `utf-8` | Publisher |
| `delivery-mode` | `2` (persistent) | Publisher |
| `message-id` | = `messageId` | Publisher |
| `correlation-id` | = `correlationId` | Publisher |
| `timestamp` | Unix ms | Publisher |
| `x-import-id` | UUID | Publisher |
| `x-order-key` | string | Publisher |
| `x-retry-count` | int | Publisher on retry |
| `x-tenant-id` | UUID (future) | Publisher |

### 9.6 Payload Size Limits

| Limit | Value | Handling |
|-------|-------|----------|
| Max body size | 512 KB | Reject at API validation |
| Larger payloads | — | Store in DB / S3; message carries `originalPayloadRef` only |

---

## 10. Idempotency

### 10.1 Three Layers

```mermaid
flowchart TB
    API[REST API Layer]
    REDIS[Redis Layer]
    DB[Database Layer]

    API -->|Idempotency-Key header| REDIS
    API -->|Natural key unique| DB
    CONSUMER[Consumer Layer] -->|messageId + business key| DB
```

### 10.2 Layer 1 — REST API (Synchronous)

| Mechanism | Key | Behaviour |
|-----------|-----|-----------|
| **Client idempotency header** | `Idempotency-Key: {client-generated}` | Required for `POST /api/v1/orders/import` |
| **Natural business key** | `{channel, marketplaceAccountId, externalOrderId}` | DB `UNIQUE` constraint |
| **Redis fast path** | `idempotency:api:{apiClientId}:{Idempotency-Key}` TTL 72h | Return cached 202 response on replay |

**API responses:**

| Case | HTTP | Body |
|------|------|------|
| New import | `202 Accepted` | `{ importId, status: "ACCEPTED", statusUrl }` |
| Same `Idempotency-Key` | `202 Accepted` | **Identical** cached response |
| Same business key, different idempotency key | `409 Conflict` | `{ error: "ORDER_ALREADY_EXISTS", existingImportId }` |

**Why cache full 202 response:** Client retries on network timeout must get same `importId` — critical for poll workflow.

### 10.3 Layer 2 — Redis (Consumer Fast Path)

| Key pattern | TTL | Purpose |
|-------------|-----|---------|
| `processed:msg:{messageId}` | 7 days | Skip duplicate message delivery |
| `processing:import:{importId}` | 15 min | Detect concurrent processing (optional lock) |

**Why Redis + DB:** Redis for speed; `platform.processed_event` as fallback when Redis evicts or fails.

### 10.4 Layer 3 — Database (Authoritative)

| Constraint / table | Purpose |
|--------------------|---------|
| `UNIQUE (channel, idempotency_key)` on `integration_message` | Ingest dedup |
| `UNIQUE (channel, marketplace_account_id, external_order_id, created_at)` on `orders` | Business dedup |
| `platform.processed_event (event_id, consumer_name)` | Consumer dedup |
| Status check before processing | `IF status = PROCESSED THEN ack skip` |

### 10.5 Idempotency on Retry

**Same `messageId` republication on retry** — intentionally reuse original `messageId` so consumer dedup does not treat retry as new work.

**New `messageId` only when:** Manual DLQ replay (ops explicitly creates new attempt with `x-replay=true` header).

---

## 11. Ordering Guarantee

### 11.1 What We Guarantee

| Scope | Guarantee | Mechanism |
|-------|-----------|-----------|
| **Per `orderKey`** | Strict FIFO processing | Consistent-hash to fixed shard queue + single consumer per shard recommended |
| **Across different orders** | No ordering | Parallel shards |
| **Domain events for same aggregate** | Causal order best-effort | Single partition + `causationId` chain; consumers detect gaps |
| **API accept order vs process** | Accept always before process | Outbox FIFO per `importId` |

### 11.2 What We Do NOT Guarantee

| Scenario | Behaviour |
|----------|-----------|
| Update arrives before create (misordered client) | Rejected or queued until create exists (see §11.4) |
| Global cross-channel ordering | Not needed |
| Inventory event before order event globally | Not guaranteed; saga design handles |

### 11.3 Consistent Hash Sharding

```text
orderKey = channel + ":" + accountId + ":" + externalOrderId
shard   = hash(orderKey) mod N
queue   = oms.order.process-{shard}
```

| Parameter | Initial value |
|-----------|---------------|
| `N` (shards) | 4 |
| Consumers per shard | 1 (strict order) or 2 (if idempotent step-level keys) |

**Why 1 consumer per shard for MVP:** Guarantees FIFO per order without application locking.

**Scale path:** Increase `N` (add shards) — **cannot** change N without rehashing; plan headroom (start with 8 if expecting growth).

### 11.4 Order Update Messages

`POST /api/v1/orders/import` with `messageType: ImportOrderUpdateCommand.v1` for same `orderKey`:

- Routes to **same shard** → processed after prior messages for that key
- If order not yet created: consumer **nacks to delay queue** (ordered retry) or stores in `pending_update` table

**Why not separate update queue:** Would break ordering relative to create on same order.

### 11.5 Version / Sequence Field

Optional header `x-order-sequence: 3` — consumer rejects if `expectedSequence != lastProcessed + 1`, nacks to delay queue.

**Use when:** Client sends create + update in rapid succession over separate API calls.

---

## 12. Failure Recovery

### 12.1 Failure Scenarios & Recovery

| Scenario | Detection | Recovery |
|----------|-----------|----------|
| API returned 202 but outbox not published | `integration_message.status = ACCEPTED` AND `outbox.sent_at IS NULL` > 2 min | Outbox poller retry (automatic) |
| Message published, consumer crashed before ack | Unacked message redelivered on restart | Consumer idempotency |
| Transient DB outage | Consumer retry exhaust | Delay queues → DLQ → alert |
| Permanent validation failure | DLQ + `REJECTED` | Fix data → manual replay from ops |
| Partial saga (order created, inventory failed) | Order `CANCELLED`, import `COMPLETED` | Ops review; manual restock if needed |
| RabbitMQ cluster failure | Publisher confirms fail; outbox unsent | Outbox poller retries when broker recovers |
| Redis unavailable | Idempotency falls back to DB | Slower but correct |

### 12.2 Reconciliation Jobs (Scheduled)

| Job | Schedule | Query / action |
|-----|----------|----------------|
| `stale-accepted-imports` | every 5 min | `status=ACCEPTED AND created_at < now()-15min` → republish from outbox |
| `stuck-processing` | every 10 min | `status=PROCESSING AND updated_at < now()-30min` → alert + optional republish |
| `outbox-sweep` | every 30 sec | Unsent outbox rows |
| `dlq-depth-check` | every 1 min | Alert if DLQ > threshold |

All jobs use **ShedLock** — single runner in cluster.

### 12.3 Manual Replay (Ops API)

```text
POST /ops/api/v1/imports/{importId}/replay
POST /ops/api/v1/dlq/{queueName}/messages/{deliveryTag}/replay
```

| Replay type | Behaviour |
|-------------|-----------|
| **Import replay** | New message with new `messageId`, same payload, `x-replay=true` |
| **DLQ replay** | Republish to original exchange + routing key; ops confirms |

**Guard:** Replay blocked if order already `CONFIRMED` unless `force=true` (admin role).

### 12.4 Client Recovery (Polling)

```text
GET /api/v1/orders/imports/{importId}
```

| Response `status` | Client action |
|-------------------|---------------|
| `ACCEPTED` | Keep polling (exponential backoff) |
| `PROCESSING` | Keep polling |
| `COMPLETED` | Use `orderId` in response |
| `FAILED` | Retry with **same** `Idempotency-Key` if transient; new key if new attempt |
| `REJECTED` | Fix payload; new import |
| `DUPLICATE` | Treat as success |

**Why polling not WebSocket for MVP:** Simpler; sufficient for B2B integrators.

### 12.5 Disaster Recovery

| Asset | RPO | RTO | Notes |
|-------|-----|-----|-------|
| PostgreSQL (import records) | ≤ 15 min | ≤ 4 h | Source of truth; rebuild queue from outbox |
| RabbitMQ messages | Best effort | — | Unacked messages may replay; idempotency required |
| Redis | None required | — | Rebuild from DB |

**Rebuild queue from DB procedure:**

```text
1. SELECT * FROM integration.integration_message WHERE status IN ('ACCEPTED','PROCESSING')
2. Republish ImportOrderCommand to oms.ingest
3. Consumers idempotently skip already-PROCESSED
```

---

## 13. End-to-End Flows

### 13.1 Happy Path — REST Import

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant API as REST API
    participant DB as PostgreSQL
    participant OB as Outbox Poller
    participant RMQ as RabbitMQ
    participant ACC as accepted consumer
    participant PROC as process shard consumer
    participant INV as Inventory (saga)

    Client->>API: POST /api/v1/orders/import + Idempotency-Key
    API->>API: Validate schema + auth
    API->>DB: INSERT integration_message ACCEPTED + outbox
    DB-->>API: commit
    API-->>Client: 202 { importId, statusUrl }

    OB->>DB: poll outbox
    OB->>RMQ: publish ImportOrderCommand.v1
    OB->>DB: mark outbox sent

    RMQ->>ACC: deliver
    ACC->>ACC: dedup check
    ACC->>RMQ: forward to hash shard (ProcessOrderCommand)
    ACC->>RMQ: ack

    RMQ->>PROC: deliver (orderKey shard)
    PROC->>DB: create order RECEIVED + order_events
    PROC->>INV: reserve inventory (in-process port or command)
    INV->>DB: reservation + confirm order
    PROC->>DB: integration_message COMPLETED + outbox events
    PROC->>RMQ: ack

    OB->>RMQ: publish order.confirmed.v1
```

### 13.2 Transient Failure Path

```mermaid
sequenceDiagram
    participant PROC as process consumer
    participant DB as PostgreSQL
    participant DLY as delay queue
    participant DLQ as DLQ

    PROC->>DB: processing fails (connection timeout)
    PROC->>PROC: nack requeue=false
    PROC->>DLY: publish retryCount+1 (5s TTL)
    Note over DLY: wait 5s
    DLY->>PROC: redeliver via ingest exchange
    alt success on retry
        PROC->>DB: commit
        PROC->>PROC: ack
    else max retries
        PROC->>DLQ: route via DLX
    end
```

### 13.3 Bulk REST Import (Optional Extension)

| Approach | Design |
|----------|--------|
| `POST /api/v1/orders/import/batch` | Returns `batchId` 202 immediately |
| Each row | Separate `importId` + message, or single batch message split by dispatcher |
| **Recommendation** | One message per order (same as single import) — simpler idempotency; batch API loops internally |

---

## 14. Operational Concerns

### 14.1 Metrics

| Metric | Alert |
|--------|-------|
| `oms_import_accepted_total` | — |
| `oms_import_completed_total` | — |
| `oms_import_duration_seconds` p95 | > 30s |
| `oms_queue_depth{queue}` | > 1000 for 5 min |
| `oms_dlq_depth{queue}` | > 0 (warning), > 10 (critical) |
| `oms_outbox_lag_seconds` | > 60s |
| `oms_consumer_retry_total` | spike detection |

### 14.2 Logging

Every log line includes: `correlationId`, `importId`, `orderKey`, `messageId`, `shard`.

### 14.3 Queue Migration to Microservices

| Monolith consumer | Extracted service |
|-------------------|-------------------|
| `oms.order.process-*` in `oms-order` module | `order-service` consumes same queue names |
| `oms.integration.outbound` | `integration-service` |
| **Binding unchanged** | Other services reconnect to same RabbitMQ cluster |

---

## 15. ADR Summary

| ID | Decision | Rationale |
|----|----------|-----------|
| ADR-MSG-001 | 202 only after DB commit + outbox | Broker-independent durability |
| ADR-MSG-002 | Separate command plane (direct/hash) and event plane (topic) | Clear ingress vs pub/sub |
| ADR-MSG-003 | Consistent-hash sharding by `orderKey` | Per-order FIFO without single queue |
| ADR-MSG-004 | TTL delay queues for retry | Avoid head-of-line blocking |
| ADR-MSG-005 | Manual ack after DB commit | No message loss on crash |
| ADR-MSG-006 | `nack(requeue=false)` always | Explicit retry/DLQ routing |
| ADR-MSG-007 | Three-layer idempotency (API/Redis/DB) | Effective exactly-once |
| ADR-MSG-008 | Reuse `messageId` on auto-retry | Consumer dedup safe |
| ADR-MSG-009 | Quorum queues in production | HA |
| ADR-MSG-010 | Import COMPLETED ≠ marketplace synced | Correct API semantics |
| ADR-MSG-011 | Reconciliation jobs for stale ACCEPTED | Closes outbox/broker gap |
| ADR-MSG-012 | Versioned `messageType` and routing keys | Evolution without breaking |

---

## Appendix A — REST API Contract (Async Import)

| Endpoint | Description |
|----------|-------------|
| `POST /api/v1/orders/import` | Submit single order import |
| `GET /api/v1/orders/imports/{importId}` | Poll import status |
| `POST /api/v1/orders/import/batch` | Batch submit (optional) |
| `POST /ops/api/v1/imports/{importId}/replay` | Ops replay |
| `GET /ops/api/v1/dlq/{queue}/messages` | List DLQ messages |

### Required Headers

| Header | Required |
|--------|----------|
| `Authorization` | Yes |
| `Idempotency-Key` | Yes (POST) |
| `X-Correlation-Id` | Optional (generated if absent) |
| `Content-Type: application/json` | Yes |

---

## Appendix B — Related Documents

- [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md)
- [MARKETPLACE_OMS_DATABASE_DESIGN.md](./MARKETPLACE_OMS_DATABASE_DESIGN.md)
- *Next:* RabbitMQ broker IaC / definitions export (JSON)
- *Next:* OpenAPI spec for import endpoints

---

## Appendix C — Open Decisions

1. **Shard count N at launch** — recommend 8 for headroom.
2. **Single vs dual consumer on accepted queue** — dual OK (stateless forward).
3. **Import COMPLETED timing** — after order CONFIRMED or after RECEIVED only?
4. **Webhook reuse** — same `oms.ingest` pipeline with `source: WEBHOOK` (recommended yes).
