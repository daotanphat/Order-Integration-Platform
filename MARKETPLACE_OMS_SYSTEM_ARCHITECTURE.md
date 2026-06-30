# Marketplace Aggregator OMS — System Architecture

> **Status:** Architecture design (pre-implementation)  
> **Basis:** [MARKETPLACE_OMS_BUSINESS_ANALYSIS.md](./MARKETPLACE_OMS_BUSINESS_ANALYSIS.md)  
> **Style:** Modular monolith · DDD-lite · Hexagonal · Event-driven · Microservice-ready

---

## Table of Contents

1. [Architecture Overview](#1-architecture-overview)
2. [Architectural Principles & Decisions](#2-architectural-principles--decisions)
3. [Module Decomposition](#3-module-decomposition)
4. [Package Structure](#4-package-structure)
5. [Component Diagram](#5-component-diagram)
6. [Request Flow](#6-request-flow)
7. [Event Flow](#7-event-flow)
8. [Database Flow](#8-database-flow)
9. [Thread Model](#9-thread-model)
10. [Queue Model](#10-queue-model)
11. [Deployment Architecture](#11-deployment-architecture)
12. [Microservice Extraction Roadmap](#12-microservice-extraction-roadmap)
13. [ADR Summary](#13-adr-summary)

---

## 1. Architecture Overview

The platform is delivered as a **single deployable Spring Boot application** composed of **Maven modules** that mirror **bounded contexts** from the business analysis. Each module owns its domain logic and exposes **ports**; **adapters** handle REST, JPA, RabbitMQ, and Redis.

Cross-module collaboration uses:

- **Synchronous in-process calls** only where a local ACID transaction is required (e.g. order confirm + inventory reserve in one saga step via application orchestration).
- **Asynchronous domain events via RabbitMQ** for everything else (downstream sync, marketplace publish, analytics projections, future service boundaries).

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                     oms-application (Spring Boot)                       │
│  ┌─────────────┐ ┌─────────────┐ ┌──────────────┐ ┌─────────────────┐ │
│  │ integration │ │    order    │ │  inventory   │ │   fulfillment   │ │
│  │ marketplace │ │   (core)    │ │    (core)    │ │   (supporting)  │ │
│  └──────┬──────┘ └──────┬──────┘ └──────┬───────┘ └────────┬────────┘ │
│         │               │               │                   │          │
│  ┌──────┴──────┐ ┌──────┴──────┐ ┌──────┴───────┐ ┌────────┴────────┐ │
│  │  catalog    │ │  analytics  │ │ integration  │ │  shared-kernel    │ │
│  │ (supporting)│ │ (read-side) │ │ downstream   │ │  (contracts)    │ │
│  └─────────────┘ └─────────────┘ └──────────────┘ └─────────────────┘ │
└─────────────────────────────────────────────────────────────────────────┘
         │ REST              │                    │
         ▼                   ▼                    ▼
   External channels    PostgreSQL            RabbitMQ + Redis
```

---

## 2. Architectural Principles & Decisions

### 2.1 Modular Monolith First (Not Microservices)

| Decision | Rationale |
|----------|-----------|
| **Single JVM, single deployment unit** | Operations team runs one artifact; debugging, tracing, and releases are simpler at MVP scale (2k–10k orders/day). |
| **Maven modules enforce boundaries** | Compile-time dependency rules prevent “big ball of mud”; `order` cannot import `integration-marketplace` internals. |
| **Shared PostgreSQL instance** | Cross-aggregate sagas (order + inventory) can use local transactions where needed; avoids distributed transaction complexity early. |

**Tradeoff accepted:** Module boundaries are conventions + build rules, not network isolation. Discipline is required in code reviews.

**Future path:** Each module becomes a service with its own DB schema already isolated — see [§12](#12-microservice-extraction-roadmap).

---

### 2.2 DDD-lite (Not Full Tactical DDD)

| Decision | Rationale |
|----------|-----------|
| **Aggregates for Order and Inventory only** | These have strong invariants (state machine, no oversell). Other areas use entities + services. |
| **Domain events as first-class** | `OrderConfirmed`, `InventoryReserved` — published to RabbitMQ after commit (outbox). |
| **No event sourcing** | Operational complexity outweighs benefit at current scale; audit via `order_event` / `integration_message` tables. |
| **Anti-Corruption Layer in integration modules** | Marketplace DTOs never enter `order.domain`. |

**Tradeoff accepted:** Some “domain logic” lives in application services where rules are orchestration-heavy (sagas). Pure DDD purists might push more into aggregates — we optimize for clarity.

---

### 2.3 Hexagonal Architecture Per Module

Each business module follows:

```text
domain  →  application  →  adapter (inbound / outbound)
```

| Layer | Responsibility |
|-------|----------------|
| **domain** | Aggregates, value objects, domain services, repository **ports** (interfaces), domain events |
| **application** | Use cases, command/query handlers, sagas, transaction boundaries |
| **adapter.inbound** | REST controllers, RabbitMQ listeners, schedulers |
| **adapter.outbound** | JPA repositories, RabbitMQ publishers, Redis gateways, HTTP clients to marketplaces |

**Why:** Adapters are swappable (mock marketplace in tests; replace JPA later). Inbound/outbound naming makes dependency direction obvious.

---

### 2.4 RabbitMQ Inside the Monolith

| Decision | Rationale |
|----------|-----------|
| **Use RabbitMQ even for in-process modules** | Same message contracts work when modules become separate services; no rewrite of event paths. |
| **Transactional outbox** | Domain write + outbox row in one DB transaction; separate poller publishes to RabbitMQ — no lost events on crash. |
| **At-least-once delivery** | Consumers must be idempotent (Redis idempotency key or DB unique constraint). |

**Alternative rejected:** Spring `ApplicationEvent` only — zero ops overhead but useless for microservice extraction and no built-in DLQ/retry semantics at scale.

---

### 2.5 PostgreSQL — Schema-per-Module

| Decision | Rationale |
|----------|-----------|
| **One database, multiple schemas:** `order`, `inventory`, `catalog`, `fulfillment`, `integration`, `analytics`, `platform` | Clear ownership; future service split = schema export/migration to dedicated DB. |
| **No cross-schema FKs** | Reference other contexts by UUID only; eventual consistency via events. |
| **Flyway per module** | Each module ships `db/migration` scripts namespaced to its schema. |

**Alternative rejected:** Table prefixes in one schema (`ord_`, `inv_`) — works but weaker boundary signal for DB-per-service migration.

---

### 2.6 Redis — Ephemeral & Coordination Only

| Use case | Why Redis (not PostgreSQL) |
|----------|---------------------------|
| Webhook idempotency keys (TTL 24–72h) | Fast `SET NX`; automatic expiry |
| Distributed lock per `skuId` during reservation | Low-latency; Redisson or custom Lua |
| Debounce buffer for inventory publish | Coalesce rapid stock changes before marketplace API calls |
| Optional ATP read cache | Reduce hot-SKU DB reads |

**Rule:** Redis is **not** a source of truth. On Redis loss, system recovers from PostgreSQL; idempotency may re-process (handlers must be safe).

---

### 2.7 REST API as Primary Integration Surface

| Surface | Consumers |
|---------|-----------|
| **Public API** (`/api/v1/...`) | Company website, future mobile ops app |
| **Webhook API** (`/webhooks/{channel}/...`) | Shopee, Lazada, TikTok |
| **Ops API** (`/ops/api/v1/...`) | Internal admin portal, CS tools |
| **Actuator** (`/actuator/...`) | Health, metrics, k8s probes |

**Why REST first:** Team familiarity, marketplace webhook compatibility, OpenAPI documentation. gRPC considered for internal future services — not needed in monolith phase.

---

### 2.8 Java 21 + Virtual Threads

| Decision | Rationale |
|----------|-----------|
| **Virtual threads for blocking I/O** (REST, JPA, HTTP client to marketplaces) | High concurrency on webhook bursts without massive platform thread pools. |
| **RabbitMQ listeners on dedicated listener containers** | Predictable backpressure; not mixed with HTTP thread pools. |

---

### 2.9 Docker-First Delivery

| Artifact | Purpose |
|----------|---------|
| `oms-application` fat JAR | Runnable application |
| `Dockerfile` multi-stage | Build + minimal runtime (Eclipse Temurin 21) |
| `docker-compose.yml` | Local/staging: app + postgres + redis + rabbitmq |
| `.env` / secrets injection | Marketplace tokens via env or mounted secrets |

---

## 3. Module Decomposition

### 3.1 Maven Module Tree

```text
marketplace-aggregator/                    (parent POM, BOM, dependency management)
├── oms-shared-kernel/                   (jar, no Spring)
├── oms-order/                           (jar)
├── oms-inventory/                       (jar)
├── oms-catalog/                         (jar)
├── oms-fulfillment/                     (jar)
├── oms-integration-marketplace/         (jar)
├── oms-integration-downstream/          (jar)
├── oms-analytics/                       (jar)
├── oms-platform/                        (jar — security, config, outbox infra, observability)
└── oms-application/                     (jar, Spring Boot main — wires all modules)
```

### 3.2 Module Responsibilities

| Module | Bounded Context | Depends On | Extractable as Service |
|--------|-----------------|------------|------------------------|
| **oms-shared-kernel** | Shared types, event envelope, IDs, money, channel enums, error codes | — | Shared library (not a service) |
| **oms-order** | Order lifecycle, canonical model, order queries | shared-kernel, catalog (port) | **order-service** |
| **oms-inventory** | Stock, reservations, ATP, adjustments | shared-kernel, catalog (port) | **inventory-service** |
| **oms-catalog** | SKU, product, channel listing map | shared-kernel | **catalog-service** |
| **oms-fulfillment** | Fulfillment orders, shipments, WMS bridge | shared-kernel, order (port) | **fulfillment-service** |
| **oms-integration-marketplace** | Webhooks, polling, ACL (Shopee/Lazada/TikTok), outbound status sync | shared-kernel, order (port), inventory (port) | **marketplace-integration-service** |
| **oms-integration-downstream** | ERP, CRM, BI adapters | shared-kernel | **downstream-integration-service** |
| **oms-analytics** | Read models, projections, export APIs | shared-kernel | **analytics-service** |
| **oms-platform** | Security, outbox poller, RabbitMQ config, Flyway orchestration, global exception handling | shared-kernel | Stays infra / API gateway later |
| **oms-application** | `@SpringBootApplication`, component scan, Docker entrypoint | all modules | Becomes thin **API gateway + BFF** or removed |

### 3.3 Dependency Rules (Enforced via Maven + ArchUnit)

```text
allowed:
  integration-*  →  order | inventory | catalog  (via application PORT interfaces only)
  fulfillment    →  order  (port)
  analytics      →  (none — events only)
  order          →  shared-kernel, catalog-api
  inventory      →  shared-kernel, catalog-api

forbidden:
  order          →  integration-marketplace
  inventory      →  integration-marketplace
  any module     →  oms-application
  domain layer   →  adapter layer (in any module)
  cross-module   →  direct JPA entity access
```

**Why ports between modules:** In monolith, port implementation is an in-process `@Service` implementing the interface. After extraction, implementation becomes HTTP/gRPC client — application layer unchanged.

### 3.4 Module API Pattern

Each core module exposes a **public API submodule** or package:

```text
oms-order/
  oms-order-api/          (optional future split — for now package)
    OrderCommandPort.java
    OrderQueryPort.java
    dto/...
  oms-order-internal/     (domain + application + adapters)
```

For initial delivery, `com.company.oms.order.api` package inside `oms-order` jar is sufficient.

---

## 4. Package Structure

### 4.1 Standard Layout Per Business Module

Example: **oms-order**

```text
com.company.oms.order
├── api                              # PUBLIC — other modules may depend
│   ├── OrderCommandPort.java
│   ├── OrderQueryPort.java
│   └── dto/
│       ├── CreateOrderCommand.java
│       ├── OrderSummaryDto.java
│       └── OrderStatus.java
├── domain                           # PRIVATE
│   ├── model/
│   │   ├── Order.java               # aggregate root
│   │   ├── OrderLine.java
│   │   ├── OrderStatus.java
│   │   └── ChannelReference.java
│   ├── event/
│   │   ├── OrderReceivedEvent.java
│   │   ├── OrderConfirmedEvent.java
│   │   └── OrderCancelledEvent.java
│   ├── repository/
│   │   └── OrderRepository.java     # port
│   └── service/
│       └── OrderDomainService.java
├── application                      # PRIVATE
│   ├── command/
│   │   ├── ConfirmOrderHandler.java
│   │   └── CancelOrderHandler.java
│   ├── query/
│   │   └── SearchOrdersHandler.java
│   └── saga/
│       └── OrderConfirmationSaga.java
└── adapter                          # PRIVATE
    ├── inbound/
    │   ├── rest/
    │   │   └── OpsOrderController.java
    │   └── messaging/
    │       └── OrderEventListener.java
    └── outbound/
        ├── persistence/
        │   ├── OrderJpaEntity.java
        │   ├── OrderJpaRepository.java
        │   └── OrderRepositoryAdapter.java
        ├── messaging/
        │   └── OrderEventPublisher.java
        └── catalog/
            └── CatalogClientAdapter.java   # implements catalog port
```

### 4.2 oms-integration-marketplace

```text
com.company.oms.integration.marketplace
├── api
├── domain
│   ├── model/
│   │   ├── IntegrationMessage.java
│   │   └── MarketplaceAccount.java
│   └── acl/
│       ├── ShopeeOrderTranslator.java
│       ├── LazadaOrderTranslator.java
│       └── TikTokOrderTranslator.java
├── application
│   ├── IngestWebhookHandler.java
│   ├── PollOrdersJob.java
│   ├── PublishStatusHandler.java
│   └── ReconciliationJob.java
└── adapter
    ├── inbound/
    │   ├── rest/
    │   │   ├── ShopeeWebhookController.java
    │   │   ├── LazadaWebhookController.java
    │   │   └── TikTokWebhookController.java
    │   └── scheduling/
    └── outbound/
        ├── persistence/
        ├── messaging/
        ├── redis/
        │   └── IdempotencyStore.java
        └── http/
            ├── ShopeeApiClient.java
            ├── LazadaApiClient.java
            └── TikTokApiClient.java
```

### 4.3 oms-platform (Cross-Cutting)

```text
com.company.oms.platform
├── config/
│   ├── RabbitMqConfig.java
│   ├── RedisConfig.java
│   ├── SecurityConfig.java
│   └── JacksonConfig.java
├── outbox/
│   ├── OutboxEntity.java
│   ├── OutboxPoller.java
│   └── OutboxPublisher.java
├── observability/
│   ├── CorrelationIdFilter.java
│   └── MdcLoggingInterceptor.java
├── security/
│   ├── ApiKeyAuthFilter.java
│   └── Role.java
└── web/
    └── GlobalExceptionHandler.java
```

### 4.4 oms-shared-kernel

```text
com.company.oms.shared
├── domain/
│   ├── OrderId.java
│   ├── SkuId.java
│   ├── Money.java
│   ├── Channel.java              # SHOPEE, LAZADA, TIKTOK, WEBSITE
│   └── CorrelationId.java
├── event/
│   ├── DomainEvent.java
│   ├── EventEnvelope.java        # eventId, type, version, payload, occurredAt
│   └── EventTypes.java
└── exception/
    ├── DomainException.java
    └── ErrorCode.java
```

### 4.5 oms-application (Bootstrap)

```text
com.company.oms
├── OmsApplication.java           # @SpringBootApplication
└── config/
    └── ModuleConfiguration.java  # optional explicit @Import / component scan roots
```

---

## 5. Component Diagram

### 5.1 Logical Component Diagram

```mermaid
flowchart TB
    subgraph External
        SHOPEE[Shopee]
        LAZADA[Lazada]
        TIKTOK[TikTok Shop]
        WEB[Company Website]
        ERP[ERP]
        CRM[CRM]
        BI[BI]
        OPS_USER[Ops / CS Users]
    end

    subgraph OMS_Application["oms-application (Monolith)"]
        subgraph Inbound_Adapters
            WH[Webhook Controllers]
            PUB_API[Public REST API]
            OPS_API[Ops REST API]
            SCHED[Schedulers]
        end

        subgraph Application_Layer
            ING[Ingest Handlers]
            ORD_APP[Order Use Cases]
            INV_APP[Inventory Use Cases]
            FUL_APP[Fulfillment Use Cases]
            SAGA[Order Confirmation Saga]
            OUTBOX[Outbox Poller]
        end

        subgraph Domain_Layer
            ORD_DOM[Order Aggregate]
            INV_DOM[Inventory Aggregate]
            CAT_DOM[Catalog]
            ACL[Marketplace ACL]
        end

        subgraph Outbound_Adapters
            JPA[JPA Repositories]
            MQ_PUB[Event Publisher]
            MQ_SUB[Event Consumers]
            REDIS[Redis Gateway]
            HTTP[Marketplace HTTP Clients]
        end
    end

    subgraph Infrastructure
        PG[(PostgreSQL)]
        RD[(Redis)]
        RMQ[RabbitMQ]
    end

    SHOPEE & LAZADA & TIKTOK --> WH
    WEB --> PUB_API
    OPS_USER --> OPS_API

    WH --> ING --> ACL --> ORD_APP
    ING --> REDIS
    PUB_API --> ORD_APP
    OPS_API --> ORD_APP & INV_APP & FUL_APP

    ORD_APP --> ORD_DOM
    INV_APP --> INV_DOM
    SAGA --> ORD_APP & INV_APP
    FUL_APP --> ORD_APP

    ORD_DOM & INV_DOM & CAT_DOM --> JPA --> PG
    ORD_APP & INV_APP --> MQ_PUB --> RMQ
    RMQ --> MQ_SUB --> OUTBOX
    OUTBOX --> PG
    MQ_SUB --> HTTP
    HTTP --> SHOPEE & LAZADA & TIKTOK

    SCHED --> ING
    MQ_SUB --> ERP & CRM & BI
```

### 5.2 Component Responsibilities

| Component | Responsibility |
|-----------|----------------|
| **Webhook Controllers** | Verify signature, extract idempotency key, ACK &lt; 500ms, enqueue work |
| **ACL Translators** | Map channel payload → `CreateOrderCommand` |
| **Order Aggregate** | State machine, invariants, emit domain events |
| **Inventory Aggregate** | Reserve/release stock, ATP calculation |
| **Order Confirmation Saga** | Orchestrate confirm → reserve → emit `OrderConfirmed` or compensate |
| **Outbox Poller** | Read `platform.outbox`, publish to RabbitMQ, mark sent |
| **Event Consumers** | Marketplace status sync, analytics projection, ERP/CRM |
| **Redis Gateway** | Idempotency, locks, debounce |

---

## 6. Request Flow

### 6.1 Marketplace Webhook — Order Created (Primary Path)

```mermaid
sequenceDiagram
    autonumber
    participant MP as Marketplace
    participant LB as Load Balancer
    participant WH as Webhook Controller
    participant RD as Redis
    participant APP as Ingest Handler
    participant ACL as ACL Translator
    participant ORD as Order Module
    participant PG as PostgreSQL
    participant OB as Outbox Poller
    participant RMQ as RabbitMQ

    MP->>LB: POST /webhooks/shopee/orders
    LB->>WH: forward request
    WH->>WH: verify HMAC signature
    WH->>RD: SET idempotency-key NX EX 72h
    alt duplicate
        RD-->>WH: key exists
        WH-->>MP: 200 OK (no-op)
    else new
        RD-->>WH: OK
        WH->>APP: enqueue / async invoke
        WH-->>MP: 200 OK (< 500ms)
        APP->>ACL: translate payload
        ACL-->>APP: CreateOrderCommand
        APP->>ORD: receiveOrder(command)
        ORD->>PG: BEGIN; insert order; insert outbox; COMMIT
        OB->>PG: poll unsent outbox
        OB->>RMQ: publish OrderReceived.v1
    end
```

**Decision points:**

1. **Fast ACK before persistence** — Marketplace retries on timeout; we ACK after idempotency check, process async. Risk: crash before persist → reconciliation job recovers via polling.
2. **Idempotency in Redis** — Duplicate webhooks return 200 without double insert.
3. **Raw payload stored** in `integration.integration_message` before translation — audit & replay.

### 6.2 Ops User — Search Orders (Read Path)

```mermaid
sequenceDiagram
    participant User as Ops User
    participant API as Ops REST Controller
    participant QRY as SearchOrdersHandler
    participant PG as PostgreSQL

    User->>API: GET /ops/api/v1/orders?channel=SHOPEE&status=CONFIRMED
    API->>API: JWT / RBAC check
    API->>QRY: search(criteria)
    QRY->>PG: SELECT from order schema (indexed)
    PG-->>QRY: rows
    QRY-->>API: OrderSummaryDto list
    API-->>User: 200 JSON
```

**Decision:** Queries hit OLTP directly in MVP. At scale, `oms-analytics` read models serve search — CQRS evolution without rewrite of write path.

### 6.3 Website — Submit Order (Synchronous API)

```mermaid
sequenceDiagram
    participant WEB as Company Website
    participant API as Public API
    participant SAGA as Order Saga
    participant ORD as Order Module
    participant INV as Inventory Module
    participant PG as PostgreSQL

    WEB->>API: POST /api/v1/orders (API key)
    API->>SAGA: placeOrder(command)
    SAGA->>ORD: createOrder()
    ORD->>PG: insert order (RECEIVED)
    SAGA->>INV: reserveStock(orderId, lines)
    INV->>PG: update stock + reservation
    alt reservation failed
        SAGA->>ORD: cancel(orderId, OUT_OF_STOCK)
        API-->>WEB: 409 Conflict
    else success
        SAGA->>ORD: confirm(orderId)
        ORD->>PG: update status + outbox event
        API-->>WEB: 201 Created + orderId
    end
```

**Decision:** Website gets **synchronous** confirmation because we control the channel. Marketplaces are async (already accepted on their side).

### 6.4 Manual Replay — Dead Letter Queue

```mermaid
sequenceDiagram
    participant OPS as Ops Admin
    participant API as Ops API
    participant DLQ as DLQ Consumer
    participant H as Original Handler

    OPS->>API: POST /ops/api/v1/integration/replay/{messageId}
    API->>DLQ: requeue message
    DLQ->>H: reprocess with same idempotency key
    H-->>API: success / failure
    API-->>OPS: 200 / 422
```

---

## 7. Event Flow

### 7.1 Domain Event Lifecycle

```mermaid
flowchart LR
    subgraph Write Path
        A[Aggregate mutation] --> B[Insert domain row]
        B --> C[Insert outbox row same TX]
        C --> D[Commit]
    end

    subgraph Publish Path
        D --> E[Outbox Poller]
        E --> F[RabbitMQ Exchange]
    end

    subgraph Consume Path
        F --> G[Queue: order.events]
        F --> H[Queue: inventory.events]
        F --> I[Queue: integration.outbound]
        F --> J[Queue: analytics.projection]
        G & H & I & J --> K[Idempotent Handlers]
    end
```

### 7.2 Core Event Catalog (Versioned)

| Event | Producer | Consumers | Trigger |
|-------|----------|-----------|---------|
| `OrderReceived.v1` | order | analytics | After ingest |
| `OrderConfirmed.v1` | order | inventory (if not sync), fulfillment, analytics, downstream | Saga complete |
| `OrderCancelled.v1` | order | inventory, integration, analytics | Cancel / compensate |
| `InventoryReserved.v1` | inventory | analytics | Reservation success |
| `InventoryReleased.v1` | inventory | integration (publish stock) | Cancel / adjust |
| `StockLevelChanged.v1` | inventory | integration-marketplace | ATP change |
| `ShipmentCreated.v1` | fulfillment | order, integration-marketplace | Ship confirm |
| `OrderShipped.v1` | order | integration-marketplace, downstream | Status sync |

**Envelope format** (shared-kernel):

```json
{
  "eventId": "uuid",
  "eventType": "OrderConfirmed.v1",
  "occurredAt": "2026-06-30T10:00:00Z",
  "correlationId": "uuid",
  "aggregateId": "order-uuid",
  "payload": { }
}
```

### 7.3 Order Confirmation Saga (Event-Driven)

```mermaid
stateDiagram-v2
    [*] --> Received: OrderReceived
    Received --> Confirming: Start saga
    Confirming --> Reserved: InventoryReserved
    Reserved --> Confirmed: Mark confirmed + OrderConfirmed.v1
    Confirming --> Compensating: Reservation failed
    Compensating --> Cancelled: OrderCancelled.v1
    Confirmed --> [*]
    Cancelled --> [*]
```

**Decision:** Saga orchestrator lives in `oms-order.application.saga` but calls `InventoryCommandPort`. On failure, emits compensating `OrderCancelled` — no 2PC.

### 7.4 Inventory → Marketplace Publish Flow

```mermaid
sequenceDiagram
    participant INV as Inventory Module
    participant RMQ as RabbitMQ
    participant INT as Integration Consumer
    participant RD as Redis Debounce
    participant API as Marketplace API

    INV->>RMQ: StockLevelChanged.v1
    RMQ->>INT: consume
    INT->>RD: debounce key sku:{id} 30s
    alt first in window
        INT->>API: updateStock(listingId, qty)
        API-->>INT: 200
    else debounced
        INT-->>INT: skip (later job flushes)
    end
```

**Decision:** Debounce protects against marketplace rate limits when many orders hit same SKU.

---

## 8. Database Flow

### 8.1 Schema Layout

```text
PostgreSQL: oms_db
├── platform          # outbox, shedlock, flyway history
├── integration       # integration_message, marketplace_account, sync_outbox
├── catalog           # product, sku, channel_listing
├── order             # orders, order_line, order_event (audit)
├── inventory         # stock_position, reservation, adjustment
├── fulfillment       # fulfillment_order, shipment, shipment_line
└── analytics         # order_fact, daily_channel_summary (projections)
```

### 8.2 Entity Relationship (Cross-Schema — Logical Only)

```mermaid
erDiagram
    ORDER ||--|{ ORDER_LINE : contains
    ORDER {
        uuid id PK
        varchar channel
        varchar external_order_id
        varchar status
        timestamptz created_at
    }
    ORDER_LINE {
        uuid id PK
        uuid order_id FK
        uuid sku_id "logical ref"
        int quantity
    }
    SKU ||--o{ CHANNEL_LISTING : maps
    SKU ||--o{ STOCK_POSITION : has
    STOCK_POSITION ||--o{ RESERVATION : holds
    RESERVATION {
        uuid id PK
        uuid order_line_id "logical ref"
        uuid sku_id
        int quantity
    }
    INTEGRATION_MESSAGE {
        uuid id PK
        varchar channel
        text raw_payload
        varchar status
    }
    OUTBOX {
        uuid id PK
        varchar event_type
        jsonb payload
        timestamptz sent_at
    }
```

**No FK from `order.order_line.sku_id` → `catalog.sku.id`** — validated via application service; allows catalog service extraction.

### 8.3 Write Flow — Order + Outbox (Single Transaction)

```text
BEGIN;
  INSERT INTO order.orders (...);
  INSERT INTO order.order_lines (...);
  INSERT INTO platform.outbox (event_type, payload, ...);
  INSERT INTO integration.integration_message (raw_payload, status='PROCESSED');
COMMIT;
-- Outbox poller (separate thread) publishes after commit
```

### 8.4 Read Flow — CQRS Evolution

| Phase | Read source |
|-------|-------------|
| **MVP** | Query `order` schema directly |
| **Phase 2** | Analytics consumer builds `analytics.order_fact`; ops search uses materialized view |
| **Phase 3** | Read replica or dedicated analytics DB |

### 8.5 Migration & Schema Ownership

| Module | Flyway location | Schema |
|--------|-----------------|--------|
| oms-platform | `classpath:db/migration/platform` | `platform` |
| oms-order | `classpath:db/migration/order` | `order` |
| oms-inventory | `classpath:db/migration/inventory` | `inventory` |
| ... | ... | ... |

Spring Boot runs all migrations at startup — single `spring.flyway.locations` aggregating module paths.

---

## 9. Thread Model

### 9.1 Runtime Thread Pools

```mermaid
flowchart TB
    subgraph HTTP["HTTP Layer (Tomcat + Virtual Threads)"]
        VT1[Webhook requests]
        VT2[Public / Ops API]
    end

    subgraph Async["@Async / Task Executor"]
        A1[Post-ACK webhook processing]
        A2[Outbox poller]
    end

    subgraph Rabbit["RabbitMQ Listener Containers"]
        L1[order-events-listener]
        L2[inventory-events-listener]
        L3[integration-outbound-listener]
        L4[analytics-projection-listener]
    end

    subgraph Scheduler["@Scheduled + ShedLock"]
        S1[Poll marketplaces]
        S2[Reconciliation jobs]
        S3[Outbox retry sweep]
    end

    VT1 -->|after ACK| A1
    A2 --> Rabbit
    Rabbit --> L1 & L2 & L3 & L4
```

### 9.2 Thread Pool Configuration (Conceptual)

| Pool | Technology | Sizing (initial) | Work |
|------|------------|------------------|------|
| **HTTP** | Virtual threads (Java 21) | Unbounded VT on carrier pool | REST, webhooks |
| **applicationTaskExecutor** | `ThreadPoolTaskExecutor` | core=4, max=16, queue=500 | Async ingest, internal tasks |
| **rabbitListenerContainer** | SimpleAsync or direct | concurrency 2–8 per queue | Event consumers |
| **scheduler** | `@Scheduled` + ShedLock | 1 instance per job (cluster-safe) | Polling, reconciliation |

### 9.3 Concurrency Decisions

| Concern | Strategy |
|---------|----------|
| **Inventory hot SKU** | Redis distributed lock `lock:sku:{id}`; serialise reservations per SKU |
| **Same order concurrent webhooks** | Idempotency on `channel+externalOrderId`; DB unique constraint |
| **Outbox polling** | ShedLock ensures single poller in multi-instance deployment |
| **Virtual threads** | Enable for Tomcat; blocking JPA/HTTP safe without thread explosion |

### 9.4 What Runs Where

| Operation | Thread |
|-----------|--------|
| Webhook signature verify + Redis idempotency | HTTP (virtual) |
| Heavy translation + DB write | `applicationTaskExecutor` |
| Domain event publish | Outbox poller thread |
| Marketplace API call | Rabbit listener thread (never block HTTP) |
| Batch reconciliation | Scheduler thread |

---

## 10. Queue Model

### 10.1 Exchange Topology

```text
Exchange: oms.events (topic, durable)

Bindings:
  order.*        → queue.oms.order.events
  inventory.*    → queue.oms.inventory.events
  fulfillment.*  → queue.oms.fulfillment.events
  integration.*  → queue.oms.integration.outbound
  analytics.*    → queue.oms.analytics.projection

Dead letter:
  Exchange: oms.dlx (direct)
  Each main queue → DLQ via x-dead-letter-exchange
```

### 10.2 Queue Inventory

| Queue | Routing Keys | Consumer Module | Prefetch | Concurrency |
|-------|--------------|-----------------|----------|-------------|
| `oms.order.events` | `order.*` | order, fulfillment | 10 | 2–4 |
| `oms.inventory.events` | `inventory.*` | integration-marketplace | 10 | 2–4 |
| `oms.integration.outbound` | `integration.*` | integration-marketplace, downstream | 5 | 2–8 |
| `oms.analytics.projection` | `analytics.*`, `order.*`, `inventory.*` | analytics | 20 | 2–4 |
| `oms.order.ingest` | — (direct queue) | integration → order | 10 | 4–8 |
| `oms.dlq.order` | — | manual replay | 1 | 1 |

**Decision:** Dedicated `oms.order.ingest` work queue for webhook payload processing — decouples HTTP ACK from order module processing rate.

### 10.3 Message Flow Diagram

```mermaid
flowchart TB
    subgraph Producers
        OB[Outbox Poller]
        WH[Webhook Handler]
    end

    subgraph Exchanges
        EX[oms.events TOPIC]
        DLX[oms.dlx DIRECT]
        ING[oms.ingest DIRECT]
    end

    subgraph Queues
        Q1[oms.order.events]
        Q2[oms.inventory.events]
        Q3[oms.integration.outbound]
        Q4[oms.analytics.projection]
        Q5[oms.order.ingest]
        DQ[oms.dlq.*]
    end

    WH --> Q5
    Q5 --> order_consumer[Order Ingest Consumer]
    OB --> EX
    EX --> Q1 & Q2 & Q3 & Q4
    Q1 & Q2 & Q3 & Q4 -.->|nack / expire| DLX --> DQ
```

### 10.4 Reliability Settings

| Setting | Value | Why |
|---------|-------|-----|
| **Publisher confirm** | enabled | Outbox poller retries on broker NACK |
| **Consumer ack mode** | MANUAL | Ack only after handler success |
| **Retry** | 3 attempts, exponential backoff | Transient marketplace API failures |
| **DLQ** | after retries exhausted | Ops visibility; no message loss |
| **Message TTL** | none on main queues | Orders must not expire |
| **Quorum queues** | production optional | HA across RabbitMQ cluster |

### 10.5 Idempotent Consumption Pattern

```text
1. Receive message with eventId
2. Redis SET processed:{eventId} NX EX 7d
   OR INSERT INTO platform.processed_event ON CONFLICT DO NOTHING
3. If duplicate → ACK and return
4. Execute handler
5. ACK message
```

---

## 11. Deployment Architecture

### 11.1 Local / Development (Docker Compose)

```mermaid
flowchart TB
    subgraph docker_compose
        APP[oms-application:8080]
        PG[(postgres:5432)]
        RD[(redis:6379)]
        RMQ[rabbitmq:5672 / management:15672]
    end

    DEV[Developer] --> APP
    APP --> PG & RD & RMQ
```

**Services:**

| Container | Image | Purpose |
|-----------|-------|---------|
| `oms-app` | Built from `Dockerfile` | Spring Boot monolith |
| `oms-postgres` | `postgres:16-alpine` | Primary datastore |
| `oms-redis` | `redis:7-alpine` | Idempotency, locks |
| `oms-rabbitmq` | `rabbitmq:3-management-alpine` | Event bus |

### 11.2 Production (Single-Region HA)

```mermaid
flowchart TB
    subgraph Internet
        MP[Marketplaces]
        USERS[Ops Users]
    end

    subgraph DMZ
        LB[Load Balancer / WAF]
    end

    subgraph App_Tier
        APP1[oms-app replica 1]
        APP2[oms-app replica 2]
        APP3[oms-app replica N]
    end

    subgraph Data_Tier
        PG_P[(PostgreSQL Primary)]
        PG_R[(PostgreSQL Replica)]
        RD_S[(Redis Sentinel)]
        RMQ_C[RabbitMQ Cluster x3]
    end

    subgraph External_Systems
        ERP & CRM & BI
    end

    MP & USERS --> LB
    LB --> APP1 & APP2 & APP3
    APP1 & APP2 & APP3 --> PG_P & RD_S & RMQ_C
    PG_P --> PG_R
    APP1 & APP2 & APP3 --> ERP & CRM & BI
```

### 11.3 Dockerfile Strategy (Multi-Stage)

```text
Stage 1 (build):  maven:3.9-eclipse-temurin-21  →  mvn package
Stage 2 (run):    eclipse-temurin:21-jre-alpine  →  java -jar oms-application.jar
```

**JVM flags (production):** `-XX:MaxRAMPercentage=75`, container-aware defaults, `-Dspring.profiles.active=prod`.

### 11.4 Environment Profiles

| Profile | Purpose |
|---------|---------|
| `local` | docker-compose, mock marketplace optional |
| `staging` | Real sandbox marketplace APIs |
| `prod` | HA infra, secrets from vault |

### 11.5 Health & Observability

| Endpoint | Use |
|----------|-----|
| `/actuator/health/liveness` | K8s liveness |
| `/actuator/health/readiness` | Checks PG, Redis, RabbitMQ |
| `/actuator/prometheus` | Metrics scrape |
| Structured JSON logs | CorrelationId per order |

### 11.6 Scaling Knobs

| Bottleneck | Scale action |
|------------|--------------|
| Webhook burst | Horizontal pod replicas (stateless) |
| Order processing lag | Increase `oms.order.ingest` consumers |
| DB writes | Connection pool tune; read replica for queries |
| Marketplace publish | Increase integration outbound consumers + debounce |
| Outbox lag | Dedicated outbox poller instance (or increase frequency) |

### 11.7 Network & Security

| Rule | Implementation |
|------|----------------|
| TLS termination | At load balancer |
| Webhook verification | HMAC per channel in controller |
| Ops API auth | JWT (OIDC) or session — `oms-platform` security |
| Public API | API key per website client |
| Secrets | Marketplace tokens in env / HashiCorp Vault |
| DB credentials | Rotated service account; not in image |

---

## 12. Microservice Extraction Roadmap

When to split: **team size**, **independent release cadence**, or **resource isolation** — not before operational pain justifies it.

### 12.1 Extraction Order (Recommended)

```mermaid
flowchart LR
    M1[Phase 0: Modular Monolith]
    M2[Phase 1: integration-marketplace service]
    M3[Phase 2: inventory service]
    M4[Phase 3: order service]
    M5[Phase 4: analytics service]

    M1 --> M2 --> M3 --> M4 --> M5
```

| Phase | Service extracted | Why first |
|-------|-------------------|-----------|
| **1** | `integration-marketplace` | Highest change rate (API churn), isolates failures from core |
| **2** | `inventory` | Hot path scaling, lock contention |
| **3** | `order` | Core brain — extract when boundaries proven |
| **4** | `analytics` | Natural read-side split (CQRS) |

### 12.2 What Changes on Extraction

| Monolith artifact | Microservice equivalent |
|-------------------|-------------------------|
| In-process `OrderCommandPort` impl | REST/gRPC client |
| Shared PostgreSQL schema | Dedicated DB (schema export) |
| RabbitMQ same exchanges | Same routing keys — consumers move with service |
| Single Dockerfile | Per-service image |
| `oms-application` | API Gateway + service jars |

### 12.3 What Stays the Same

- Event envelope & routing keys (`OrderConfirmed.v1`)
- REST API contracts (versioned OpenAPI)
- Outbox pattern per service
- Redis idempotency semantics

---

## 13. ADR Summary

| ID | Decision | Status |
|----|----------|--------|
| ADR-001 | Modular monolith over microservices for MVP | Accepted |
| ADR-002 | DDD-lite with aggregates on Order & Inventory | Accepted |
| ADR-003 | Hexagonal architecture per module | Accepted |
| ADR-004 | Schema-per-module in PostgreSQL | Accepted |
| ADR-005 | RabbitMQ for all cross-module async communication | Accepted |
| ADR-006 | Transactional outbox for reliable publish | Accepted |
| ADR-007 | Redis for idempotency & locks only (not SoT) | Accepted |
| ADR-008 | Fast webhook ACK + async processing | Accepted |
| ADR-009 | Java 21 virtual threads for HTTP | Accepted |
| ADR-010 | REST primary; OpenAPI documented | Accepted |
| ADR-011 | Docker Compose dev; container HA prod | Accepted |
| ADR-012 | No cross-schema FKs | Accepted |
| ADR-013 | Saga orchestration for order confirm + reserve | Accepted |
| ADR-014 | Port interfaces for cross-module calls | Accepted |

---

## Appendix A — Open Questions for Stakeholder Sign-Off

1. **Multi-warehouse in MVP?** Affects inventory schema and saga complexity.
2. **Synchronous vs async reserve for marketplace orders?** Current design: async saga after ingest.
3. **Which marketplace is MVP channel #1?** Drives first ACL adapter.
4. **ERP product** (SAP, NetSuite, custom)? Shapes `integration-downstream`.
5. **Single vs multi-instance from day one?** Affects ShedLock / Redis requirement at launch.

---

## Appendix B — Related Documents

- [MARKETPLACE_OMS_BUSINESS_ANALYSIS.md](./MARKETPLACE_OMS_BUSINESS_ANALYSIS.md) — business requirements source
- *Next:* Domain model deep-dive (aggregates, state machines, invariants)
- *Next:* MVP slice implementation plan
- *Next:* Individual ADR documents in `docs/adr/`
