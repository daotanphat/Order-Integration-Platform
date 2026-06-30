# Marketplace Aggregator — Central OMS

## Business Analysis (Solution Architecture View)

---

## Executive Summary

The company operates as a **multi-channel seller** on Shopee, Lazada, TikTok Shop, and its own website. Each channel maintains its own order lifecycle, identifiers, statuses, and integration contracts. Without a central system, operations fragment across spreadsheets, channel dashboards, and ad-hoc scripts.

The platform's purpose is to become the **authoritative Order Management System (OMS)** — the single operational and analytical source of truth for orders, while coordinating inventory and feeding downstream enterprise systems (ERP, CRM, BI).

This analysis assumes a **single-tenant, single-company** deployment initially (one legal entity, multiple marketplace seller accounts). Multi-brand or multi-entity expansion is noted under scalability.

---

## 1. Business Problems

### 1.1 Fragmentation & Lack of Single Source of Truth

| Problem | Impact |
|--------|--------|
| Orders live in 4+ disconnected systems | No unified view of daily volume, revenue, or fulfillment backlog |
| Different order IDs, status vocabularies, and data shapes per channel | Manual mapping, reconciliation errors, slow CS response |
| Channel-specific dashboards only | Leadership cannot answer "How are we doing today?" in one place |

### 1.2 Operational Inefficiency

| Problem | Impact |
|--------|--------|
| Staff monitor multiple seller centers | Higher labor cost, missed SLAs, human error |
| Duplicate data entry into ERP/WMS | Lag between sale and financial/warehouse record |
| Inconsistent exception handling (cancel, partial ship, address change) | Revenue leakage, customer complaints |

### 1.3 Inventory Risk

| Problem | Impact |
|--------|--------|
| Stock not synchronized in near-real-time across channels | **Overselling** — orders accepted when stock is zero |
| No centralized reservation model | Race conditions during flash sales / live commerce (TikTok) |
| Returns/restocks not propagated consistently | Phantom stock or locked inventory |

### 1.4 Fulfillment & Customer Experience

| Problem | Impact |
|--------|--------|
| Fulfillment rules differ per channel but warehouse is shared | Wrong carrier, missed cutoffs, marketplace penalties |
| Status updates not pushed back to marketplaces | Auto-cancel, seller rating damage, dispute risk |
| No unified customer history across channels | CS cannot see "this buyer ordered on Lazada last week" |

### 1.5 Financial & Compliance

| Problem | Impact |
|--------|--------|
| Marketplace fees, subsidies, and settlement timing differ | Margin reporting is inaccurate without normalized financial attributes |
| Tax/invoice rules vary by channel and region | Audit risk if ERP receives incomplete data |
| Refunds/chargebacks handled per channel | Accounting reconciliation delays |

### 1.6 Reporting & Decision-Making

| Problem | Impact |
|--------|--------|
| BI built on exports and manual joins | Stale dashboards, inconsistent KPIs |
| No channel-level profitability view | Poor decisions on where to invest marketing/stock |
| No operational metrics (pick-pack-ship time, cancel rate by channel) | Cannot optimize warehouse or integrations |

### 1.7 Integration & Technical Debt

| Problem | Impact |
|--------|--------|
| Point-to-point integrations (marketplace → ERP) | Brittle, hard to change, no replay/audit |
| No idempotent ingestion | Duplicate orders on webhook retries |
| No event history | Cannot debug "why did inventory drop?" or reproduce state |

### 1.8 Strategic Constraints

Without a central OMS, the company **cannot scale channels**, **cannot automate ERP**, and **cannot trust analytics** — all of which block enterprise maturity.

---

## 2. Business Workflow

### 2.1 End-to-End Order Lifecycle (Happy Path)

```mermaid
flowchart LR
    subgraph Channels
        S[Shopee]
        L[Lazada]
        T[TikTok Shop]
        W[Company Website]
    end

    subgraph OMS
        ING[Ingest & Normalize]
        VAL[Validate & Enrich]
        ORD[Persist Unified Order]
        INV[Reserve Inventory]
        FUL[Fulfillment Orchestration]
        STS[Status Management]
    end

    subgraph Downstream
        ERP[ERP]
        WMS[WMS]
        CRM[CRM]
        BI[BI / Data Warehouse]
    end

    S & L & T & W --> ING
    ING --> VAL --> ORD --> INV --> FUL
    FUL --> WMS
    ORD --> ERP & CRM & BI
    FUL --> STS
    STS --> S & L & T & W
```

**Stages (conceptual):**

1. **Order capture** — Marketplace pushes webhook or OMS polls; website posts order via API.
2. **Ingestion & deduplication** — Idempotent accept using channel + external order ID.
3. **Normalization** — Map to canonical order model (lines, buyer, shipping, payment snapshot).
4. **Validation** — SKU mapping, address sanity, fraud flags, marketplace-specific rules.
5. **Enrichment** — Internal product ID, warehouse assignment, tax category, cost snapshot.
6. **Persistence** — Unified order becomes system of record for operations.
7. **Inventory reservation** — Atomic reserve (or allocate) against central stock.
8. **Fulfillment trigger** — Create pick/pack task or send to WMS/ERP.
9. **Shipment & tracking** — Capture AWB/tracking; update OMS state.
10. **Marketplace sync** — Push shipped/delivered status per channel API rules.
11. **Settlement & closure** — Financial events to ERP; order archived with full audit trail.
12. **Analytics projection** — Events flow to BI read models.

### 2.2 Exception Workflows (Must Be First-Class)

| Scenario | Business need |
|----------|----------------|
| Buyer cancels on marketplace | Cancel reservation, sync state, notify WMS |
| Partial fulfillment | Split shipments; partial status per line |
| Out of stock after accept | Backorder, cancel line, or sourcing rule — **per channel policy** |
| Address change | Hold fulfillment; re-validate |
| Return / refund | Reverse inventory, financial adjustment, channel-specific refund API |
| Duplicate webhook | Detect and ignore (idempotency) |
| Integration failure | Retry with backoff; dead-letter queue; ops alert |

### 2.3 Inventory Synchronization Workflow

```mermaid
flowchart TB
    SRC[Stock change source]
    SRC --> |Receipt, adjustment, sale, return| CORE[Central Inventory]
    CORE --> CALC[Available-to-Promise calculation]
    CALC --> PUB[Publish stock levels]
    PUB --> SHOPEE & LAZADA & TIKTOK & WEB
```

**Sources of stock change:** warehouse receipt, cycle count, order reservation, cancellation, return restock, manual adjustment.

**Critical rule:** OMS must define **ATP (Available-to-Promise)** semantics — e.g. `on_hand - reserved - safety_stock`, possibly per warehouse and per channel allocation.

### 2.4 Reporting Workflow

- **Operational:** real-time dashboards (orders today, unshipped, SLA risk).
- **Analytical:** nightly/hourly ETL or event streaming into warehouse; dimensions: channel, SKU, region, campaign.
- **Financial:** order-level revenue, fees, COGS — aligned with ERP posting.

---

## 3. Actors

### 3.1 External Actors

| Actor | Role |
|-------|------|
| **Shopee Platform** | Sends orders, expects status/tracking updates, enforces seller SLAs |
| **Lazada Platform** | Same; different API and status model |
| **TikTok Shop** | Often higher burst traffic; live-commerce spikes |
| **Company Website** | Direct channel; full control of schema and checkout |
| **Customer (end buyer)** | Indirect; interacts via marketplaces or website |
| **Payment gateways** | Settlement data (website); marketplaces often bundle payment |
| **Logistics carriers** | Tracking numbers, delivery confirmation |
| **ERP** | Financial posting, procurement, master data (optional source of SKU cost) |
| **CRM** | Customer profile, marketing, service cases |
| **BI / Data platform** | Consumes facts and dimensions |
| **WMS** | Pick, pack, ship execution |

### 3.2 Internal Actors

| Actor | Goals |
|-------|--------|
| **Operations / OMS Admin** | Monitor orders, fix mapping errors, replay failed integrations |
| **Customer Service** | Lookup order, initiate cancel/return, communicate with buyer |
| **Warehouse staff** | Fulfill; may use WMS UI not OMS directly |
| **Inventory manager** | Adjust stock, set safety stock, channel allocations |
| **Finance** | Reconcile settlements, refunds, fees |
| **Merchandising / Catalog** | SKU mapping, listing linkage |
| **Engineering / SRE** | Operate platform, incidents, capacity |
| **Leadership** | KPIs, channel performance |

### 3.3 System Actors (software)

| System | Interaction |
|--------|-------------|
| **OMS Core** | Order + inventory authority |
| **Integration adapters** | Per-marketplace ACL |
| **Notification service** | Email/SMS/Slack alerts |
| **Scheduler** | Polling fallback, reconciliation jobs |
| **Audit & compliance store** | Immutable event log |

---

## 4. Domain Objects

Grouped by aggregate candidacy. Names are **canonical (OMS)** — each marketplace maps via anti-corruption layer.

### 4.1 Order Domain

| Object | Description |
|--------|-------------|
| **Order** | Root aggregate; lifecycle, channel reference, totals, status |
| **OrderLine** | SKU, qty, unit price, discounts, tax, fulfillment state per line |
| **OrderStatus** | Value object / state machine (e.g. `RECEIVED → CONFIRMED → ALLOCATED → SHIPPED → DELIVERED → CLOSED`) |
| **ChannelOrderReference** | External order ID + channel + seller account |
| **BuyerSnapshot** | Name, phone, email at order time (not live CRM profile) |
| **ShippingAddress** | Normalized address + validation flags |
| **PaymentSnapshot** | Method, paid amount, marketplace fee hints |
| **OrderNote** | CS/ops annotations |
| **OrderEvent** | Domain events for audit and downstream |

### 4.2 Product / Catalog Domain

| Object | Description |
|--------|-------------|
| **Product** | Internal product master |
| **SKU** | Sellable unit (size/color variant) |
| **ChannelListing** | Maps SKU ↔ marketplace listing ID |
| **Barcode / GTIN** | Warehouse identification |

### 4.3 Inventory Domain

| Object | Description |
|--------|-------------|
| **StockPosition** | On-hand per SKU per warehouse |
| **Reservation** | Tied to order line; expires or commits on ship |
| **InventoryAdjustment** | Reason-coded deltas |
| **ChannelAllocation** | Optional cap per channel |
| **ATP** | Derived: available to sell |

### 4.4 Fulfillment Domain

| Object | Description |
|--------|-------------|
| **FulfillmentOrder** | Warehouse work unit derived from order |
| **Shipment** | Carrier, tracking, packages |
| **ShipmentLine** | Qty per package |
| **FulfillmentStatus** | Picked, packed, shipped |

### 4.5 Returns & Refunds

| Object | Description |
|--------|-------------|
| **ReturnRequest** | RMA linked to order line |
| **Refund** | Amount, reason, channel sync state |
| **Restock** | Inventory inbound from return |

### 4.6 Integration & Configuration

| Object | Description |
|--------|-------------|
| **MarketplaceAccount** | Credentials, shop ID, region |
| **IntegrationMessage** | Raw payload + processing state (inbound) |
| **SyncOutbox** | Reliable outbound status to channels |
| **IdempotencyKey** | `channel + externalOrderId` |

### 4.7 Reporting (Read Models)

| Object | Description |
|--------|-------------|
| **OrderFact** | Denormalized for BI |
| **DailyChannelSummary** | Aggregates |
| **InventorySnapshot** | Point-in-time for analytics |

**Key invariant:** `Order` aggregate owns its lines and status transitions; **Inventory** aggregate owns stock mutations; cross-aggregate coordination via **domain events** and sagas (reserve on order confirm, release on cancel).

---

## 5. Bounded Context Candidates

Strategic DDD map — contexts communicate via **published language (events/APIs)**, not shared database tables.

```mermaid
flowchart TB
    subgraph Upstream
        MI[Marketplace Integration]
        WEB[Website Integration]
    end

    subgraph Core
        OM[Order Management]
        IM[Inventory Management]
        FM[Fulfillment Management]
    end

    subgraph Supporting
        CAT[Catalog & Listing]
        RET[Returns & Refunds]
        IAM[Identity & Access]
        NOT[Notifications]
    end

    subgraph Downstream
        AN[Analytics & Reporting]
        ERP_I[ERP Integration]
        CRM_I[CRM Integration]
    end

    MI --> OM
    WEB --> OM
    OM --> IM
    OM --> FM
    CAT --> OM
    CAT --> IM
    OM --> RET
    OM --> AN
    OM --> ERP_I
    OM --> CRM_I
    IM --> MI
    FM --> MI
```

| Bounded Context | Responsibility | Relationship to OMS |
|-----------------|----------------|---------------------|
| **Marketplace Integration** | Webhooks, polling, ACL per Shopee/Lazada/TikTok; idempotent ingestion | Upstream → Order Management |
| **Website Integration** | First-party checkout API | Upstream → Order Management |
| **Order Management** | Canonical order lifecycle, source of truth | **Core** |
| **Inventory Management** | Stock, reservations, ATP, channel publish | Core; tightly coupled via events/sagas |
| **Catalog & Listing** | SKU master, channel listing map | Supporting; upstream to orders/inventory |
| **Fulfillment Management** | Shipment orchestration, WMS bridge | Downstream of orders |
| **Returns & Refunds** | RMA, restock, financial reversal | Subdomain of post-sale; may start as module in Order context |
| **Analytics & Reporting** | CQRS read models, exports, BI feeds | Downstream; eventual consistency |
| **ERP Integration** | Post sales orders, sync master data | Anti-corruption layer + outbox |
| **CRM Integration** | Buyer identity enrichment, service tickets | Downstream |
| **Identity & Access** | Users, roles, API keys for website | Cross-cutting platform |
| **Notifications** | Alerts, SLA breaches | Generic subscriber to events |

**Context boundaries to defend early:**

- Do **not** let marketplace payloads leak into Order aggregate (ACL mandatory).
- Do **not** let BI queries hit OLTP order tables at scale (separate read path).
- Inventory **writes** only through Inventory context APIs/events.

---

## 6. Functional Requirements

### 6.1 Order Ingestion

| ID | Requirement |
|----|-------------|
| FR-ING-01 | Accept orders from Shopee, Lazada, TikTok Shop via webhook and scheduled poll fallback |
| FR-ING-02 | Accept orders from company website via authenticated API |
| FR-ING-03 | Guarantee idempotent ingestion (`marketplace + seller account + external order ID`) |
| FR-ING-04 | Store raw payload for audit and replay |
| FR-ING-05 | Support order updates (status change, buyer cancel) not only create |

### 6.2 Order Normalization & Management

| ID | Requirement |
|----|-------------|
| FR-ORD-01 | Map channel-specific order to canonical model |
| FR-ORD-02 | Enforce valid state transitions with audit trail |
| FR-ORD-03 | Support partial line cancellation and split fulfillment |
| FR-ORD-04 | Search/filter orders by channel, date, status, SKU, buyer |
| FR-ORD-05 | Manual intervention: hold, release, reprocess, add notes |
| FR-ORD-06 | Link internal SKU via catalog mapping; flag unmapped lines |

### 6.3 Inventory

| ID | Requirement |
|----|-------------|
| FR-INV-01 | Maintain central stock per SKU (per warehouse if multi-warehouse) |
| FR-INV-02 | Reserve stock on order confirmation; release on cancel |
| FR-INV-03 | Publish available quantity to all connected channels |
| FR-INV-04 | Support safety stock and optional per-channel allocation |
| FR-INV-05 | Record all adjustments with reason and user/system attribution |
| FR-INV-06 | Reconciliation job: compare OMS vs marketplace displayed stock |

### 6.4 Fulfillment & Channel Sync

| ID | Requirement |
|----|-------------|
| FR-FUL-01 | Generate fulfillment work from confirmed orders |
| FR-FUL-02 | Record shipment and tracking per marketplace rules |
| FR-FUL-03 | Push status updates to originating marketplace (shipped, delivered) |
| FR-FUL-04 | Retry failed outbound sync with exponential backoff |

### 6.5 Returns & Refunds (Phase 2 acceptable with stubs)

| ID | Requirement |
|----|-------------|
| FR-RET-01 | Record return requests linked to orders |
| FR-RET-02 | Restock inventory on acceptable return |
| FR-RET-03 | Sync refund status to channel where API supports |

### 6.6 Downstream Integration

| ID | Requirement |
|----|-------------|
| FR-ERP-01 | Publish order financial snapshot to ERP on ship/invoice trigger |
| FR-CRM-01 | Upsert buyer profile / order history to CRM |
| FR-BI-01 | Stream or batch export order/inventory events to analytics |
| FR-ERP-02 | Support replay of integration events for recovery |

### 6.7 Administration & Operations

| ID | Requirement |
|----|-------------|
| FR-ADM-01 | Manage marketplace credentials and connection health |
| FR-ADM-02 | Dashboard: orders today, errors, integration lag |
| FR-ADM-03 | Role-based access (ops, CS, admin, read-only finance) |
| FR-ADM-04 | Dead-letter queue review and manual replay |

### 6.8 Reporting

| ID | Requirement |
|----|-------------|
| FR-RPT-01 | Channel revenue and order count by period |
| FR-RPT-02 | Fulfillment SLA metrics |
| FR-RPT-03 | Inventory valuation and movement |
| FR-RPT-04 | Export CSV/API for external BI tools |

---

## 7. Non-Functional Requirements

### 7.1 Availability & Reliability

| ID | Requirement | Target (initial production) |
|----|-------------|----------------------------|
| NFR-AVL-01 | OMS API availability | 99.9% monthly (excluding planned maintenance) |
| NFR-AVL-02 | No order loss on marketplace delivery | At-least-once ingest + idempotency = effectively exactly-once processing |
| NFR-AVL-03 | RPO for order data | ≤ 15 minutes (DB backup/PITR) |
| NFR-AVL-04 | RTO for core OMS | ≤ 4 hours |

### 7.2 Performance & Latency

| ID | Requirement | Target |
|----|-------------|--------|
| NFR-PER-01 | Webhook acknowledgment | < 500 ms (async processing after ACK) |
| NFR-PER-02 | Order visible in OMS after ingest | p95 < 30 seconds |
| NFR-PER-03 | Ops UI order search | p95 < 2 seconds |
| NFR-PER-04 | Inventory publish to channels | p95 < 60 seconds after stock change |

### 7.3 Scalability & Throughput

| ID | Requirement |
|----|-------------|
| NFR-SCL-01 | Handle peak order burst (e.g. live sale) without backlog > 15 min |
| NFR-SCL-02 | Horizontal scale of stateless ingest workers |
| NFR-SCL-03 | Message queue decouples ingest from processing |

### 7.4 Consistency

| ID | Requirement |
|----|-------------|
| NFR-CON-01 | Strong consistency for inventory reservation (no double-sell) |
| NFR-CON-02 | Eventual consistency acceptable for BI and CRM (minutes) |
| NFR-CON-03 | Outbox pattern for reliable downstream and marketplace publish |

### 7.5 Security

| ID | Requirement |
|----|-------------|
| NFR-SEC-01 | Encrypt marketplace tokens at rest; rotate credentials |
| NFR-SEC-02 | TLS everywhere; webhook signature verification per channel |
| NFR-SEC-03 | RBAC; audit log for sensitive actions |
| NFR-SEC-04 | PII minimization; retention policy for buyer data |
| NFR-SEC-05 | PDPA/GDPR-aligned data subject handling (region-dependent) |

### 7.6 Observability

| ID | Requirement |
|----|-------------|
| NFR-OBS-01 | Structured logging with correlation ID per order |
| NFR-OBS-02 | Metrics: ingest rate, error rate, queue depth, reservation failures |
| NFR-OBS-03 | Distributed tracing across ingest → process → publish |
| NFR-OBS-04 | Alerting on integration failure rate and inventory sync drift |

### 7.7 Maintainability & Extensibility

| ID | Requirement |
|----|-------------|
| NFR-MNT-01 | New marketplace = new adapter module, not core fork |
| NFR-MNT-02 | Versioned canonical events for downstream consumers |
| NFR-MNT-03 | Feature flags for gradual rollout per channel |

### 7.8 Compliance & Audit

| ID | Requirement |
|----|-------------|
| NFR-AUD-01 | Immutable audit trail: who/what changed order and inventory |
| NFR-AUD-02 | 7-year financial record retention (adjust per local law) |
| NFR-AUD-03 | Reproducible integration replay from stored payloads |

---

## 8. Capacity Estimation

*Assumptions stated explicitly — refine with your actuals.*

### 8.1 Baseline Assumptions

| Parameter | Conservative | Moderate | Aggressive |
|-----------|--------------|----------|------------|
| Orders/day (all channels) | 2,000 | 10,000 | 50,000 |
| Avg lines per order | 2 | 2.5 | 3 |
| SKU count | 500 | 5,000 | 50,000 |
| Peak multiplier (campaign/live) | 5× | 10× | 20× |
| Retention (orders online) | 2 years | 3 years | 5 years |

### 8.2 Order Throughput

**Moderate scenario (10k orders/day):**

- Average: `10,000 / 86,400 ≈ 0.12 orders/sec`
- Peak (10×): `~1.2 orders/sec` sustained; burst pockets higher on TikTok live

**Aggressive peak (50k/day, 20× burst):**

- Peak average: `~12 orders/sec`; webhook bursts may hit **50–100 req/sec** for short windows

**Design implication:** Async ingest with queue is sufficient at moderate scale; aggressive requires **partitioned consumers** and DB write optimization (batch inserts for lines, connection pooling).

### 8.3 Storage (Orders)

Rough order record: ~5–15 KB (canonical + metadata) + raw payload ~10–50 KB.

| Scenario | Orders/year | OLTP storage (orders only) |
|----------|-------------|----------------------------|
| Moderate | 3.65M | ~50–200 GB with indexes and payloads |
| Aggressive | 18.25M | ~250 GB–1 TB |

**Mitigation:** Archive cold orders; move raw payloads to object storage after N days.

### 8.4 Inventory Sync

| SKUs | Channels | Updates/day | API calls |
|------|----------|-------------|-----------|
| 5,000 | 4 | Stock change + periodic full reconcile | Batch APIs where available; else ~5k–20k calls/day |

**Bottleneck:** Marketplace rate limits — design **delta sync** + **debouncing** (Redis) for rapid successive adjustments.

### 8.5 Message Bus

| Metric | Moderate |
|--------|----------|
| Events per order (lifecycle) | ~8–15 |
| Events/day | 80k–150k |
| Peak events/sec | Low tens |

RabbitMQ is adequate; consider Kafka if event replay at scale becomes dominant.

### 8.6 Database Connections & Workers

| Component | Initial sizing |
|-----------|----------------|
| PostgreSQL | 4 vCPU, 16–32 GB RAM (moderate); read replica for reporting |
| App instances | 2–3 ingest workers, 2–3 API, 2 processors (HA) |
| Redis | 2 GB — idempotency keys, rate limit, ATP cache |
| RabbitMQ | Clustered 3-node for production |

### 8.7 Team Operability

At moderate volume, expect **1–2 integration incidents/week** without mature tooling — budget for DLQ monitoring and reconciliation jobs from day one.

---

## 9. High-Level Architecture

### 9.1 Architectural Style

- **Hexagonal (Ports & Adapters)** for domain isolation
- **Event-Driven** for cross-context and downstream sync
- **CQRS-lite** — OLTP write model + analytical read projections
- **Saga / process manager** for order confirm → reserve inventory → fulfill
- **Outbox pattern** for reliable external publication

### 9.2 Logical Layers

```mermaid
flowchart TB
    subgraph Presentation
        OPS[Ops Portal API]
        PUB[Public Website Order API]
        WH[Webhook Endpoints]
    end

    subgraph Application
        CMD[Command Handlers]
        SAG[Saga Orchestrators]
        QRY[Query Services]
    end

    subgraph Domain
        ORD_D[Order Aggregate]
        INV_D[Inventory Aggregate]
        FUL_D[Fulfillment]
    end

    subgraph Infrastructure
        PG[(PostgreSQL)]
        RD[(Redis)]
        MQ[RabbitMQ]
        S3[Object Storage]
    end

    subgraph Adapters
        SHOPEE[Shopee Adapter]
        LAZADA[Lazada Adapter]
        TIKTOK[TikTok Adapter]
        ERP_A[ERP Adapter]
        CRM_A[CRM Adapter]
        BI_A[BI Sink]
    end

    WH --> CMD
    PUB --> CMD
    OPS --> CMD & QRY
    CMD --> ORD_D & INV_D
    SAG --> ORD_D & INV_D & FUL_D
    ORD_D --> PG
    INV_D --> PG & RD
    CMD --> MQ
    MQ --> SHOPEE & LAZADA & TIKTOK & ERP_A & CRM_A & BI_A
```

### 9.3 Key Integration Patterns

| Pattern | Use |
|---------|-----|
| **Webhook + ACK fast** | Return 200 immediately; process async |
| **Idempotency store (Redis)** | Dedup inbound notifications |
| **Transactional outbox** | Marketplace status + ERP events |
| **Anti-Corruption Layer** | Per-channel translators |
| **Polling reconciliation** | Nightly "missed orders" job per marketplace |
| **Circuit breaker** | Protect OMS when channel API is down |

### 9.4 Data Architecture

| Store | Purpose |
|-------|---------|
| **PostgreSQL** | Orders, inventory, outbox, configuration — ACID |
| **Redis** | Idempotency, distributed locks for reservation, publish debounce |
| **RabbitMQ** | Domain events, integration commands |
| **Object storage** | Raw webhook payloads, exports |
| **BI warehouse** (future) | Snowflake/BigQuery/Postgres replica — analytical queries |

### 9.5 Deployment Topology (Production)

```text
                    [Load Balancer]
                           |
        +------------------+------------------+
        |                  |                  |
   [Webhook Svc]     [API Svc]          [Worker Svc]
        |                  |                  |
        +------------------+------------------+
                           |
              [PostgreSQL Primary + Replica]
                           |
        [Redis]    [RabbitMQ Cluster]    [ERP/CRM/BI]
```

Containerized (Docker/Kubernetes); secrets via vault; CI/CD with blue-green or rolling deploys.

### 9.6 Critical Path: Order + Inventory

The **highest-risk coupling** is order acceptance vs inventory reservation.

**Recommended policy options (business decision):**

| Policy | Pros | Cons |
|--------|------|------|
| **Reserve before confirm** | No oversell | Slower ACK; may reject valid marketplace orders |
| **Confirm then reserve (saga)** | Fast ingest | Brief oversell window; needs compensating cancel |
| **Channel-specific rules** | Matches marketplace behavior | More complex |

For production OMS, **saga with compensating action** is common; TikTok/Shopee flash sales may require **pre-allocated channel stock**.

---

## 10. Future Scalability Considerations

### 10.1 Channel & Business Growth

| Direction | Architectural response |
|-----------|------------------------|
| New marketplaces | Plugin adapter modules; shared ingestion pipeline |
| New regions (SG, TH, VN) | `MarketplaceAccount` per region; data residency |
| Multiple brands / entities | Tenant ID on all aggregates; isolated credentials |
| B2B wholesale channel | Separate bounded context or order type hierarchy |
| Marketplace becomes buyer (1P) | Different fulfillment rules — strategy pattern |

### 10.2 Volume & Performance

| Trigger | Evolution |
|---------|-----------|
| > 100k orders/day | Partition orders by date/tenant; dedicated ingest pool |
| Hot SKU contention | Per-SKU serialization via Redis; shard inventory |
| BI overload | Event streaming (Kafka) + dedicated warehouse |
| Global ops | Multi-region read replicas; careful write region stickiness |

### 10.3 Functional Maturity

| Phase | Capabilities |
|-------|--------------|
| **MVP** | Ingest, unified DB, manual fulfillment, basic inventory sync |
| **Phase 2** | WMS integration, returns, automated channel status |
| **Phase 3** | ERP two-way sync, advanced ATP, demand forecasting |
| **Phase 4** | Distributed order routing (multi-warehouse), ML fraud |

### 10.4 Organizational Scalability

- **Team topology:** align squads to bounded contexts (Integrations, Core OMS, Inventory, Data).
- **Contract-first APIs:** versioned events (`OrderConfirmed.v1`) for ERP/CRM decoupling.
- **Sandbox per marketplace:** certification before production credentials.

### 10.5 Risk Register (Architectural)

| Risk | Mitigation |
|------|------------|
| Marketplace API changes | Adapter versioning; contract tests |
| Overselling | Strong reservation; channel buffers |
| Duplicate orders | Idempotency + reconciliation |
| ERP downtime | Outbox queue; never block order ingest |
| Data model drift | Canonical model owned by OMS, not channels |
| Vendor lock-in on bus | Abstract event publisher port |

---

## Recommended Next Steps

Before implementation, align stakeholders on:

1. **Order volume & peak** — validate capacity table
2. **Inventory policy** — reserve timing, multi-warehouse or not
3. **ERP/CRM products** — determines integration scope
4. **MVP channel priority** — which marketplace first (risk vs volume)
5. **Fulfillment model** — in-house WMS vs manual vs 3PL
6. **Context map sign-off** — bounded contexts and team ownership

When ready, proceed to:

- **Domain model deep-dive** (aggregates, invariants, state machines)
- **Context map with integration contracts**
- **MVP slice definition** (e.g. Shopee ingest → unified order → PostgreSQL → ops query)
- **ADR set** (Architecture Decision Records) for key choices
