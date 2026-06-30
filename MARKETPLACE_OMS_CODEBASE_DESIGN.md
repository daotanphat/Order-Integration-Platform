# Marketplace Aggregator OMS — Codebase Design

> **Status:** Code structure design (pre-implementation)  
> **Java:** 21 · **Spring Boot:** 3.x  
> **Base package:** `com.company.oms`  
> **Basis:** [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md) · [MARKETPLACE_OMS_ORDER_IMPORT_PIPELINE.md](./MARKETPLACE_OMS_ORDER_IMPORT_PIPELINE.md)

---

## Table of Contents

1. [Design Conventions](#1-design-conventions)
2. [Maven Module Structure](#2-maven-module-structure)
3. [Module Dependency Graph](#3-module-dependency-graph)
4. [oms-shared-kernel](#4-oms-shared-kernel)
5. [oms-platform](#5-oms-platform)
6. [oms-catalog](#6-oms-catalog)
7. [oms-order](#7-oms-order)
8. [oms-inventory](#8-oms-inventory)
9. [oms-fulfillment](#9-oms-fulfillment)
10. [oms-integration-marketplace](#10-oms-integration-marketplace)
11. [oms-integration-downstream](#11-oms-integration-downstream)
12. [oms-analytics](#12-oms-analytics)
13. [oms-application](#13-oms-application)
14. [Cross-Module Port Matrix](#14-cross-module-port-matrix)
15. [Layer Responsibility Summary](#15-layer-responsibility-summary)

---

## 1. Design Conventions

### 1.1 Layer Rules

| Layer | Package suffix | May depend on | Spring annotations |
|-------|----------------|---------------|-------------------|
| **api** | `.api` | shared-kernel only | None on interfaces |
| **domain** | `.domain` | shared-kernel, same-module domain | None |
| **application** | `.application` | domain, api (other modules) | `@Service`, `@Transactional` on handlers |
| **adapter.inbound** | `.adapter.inbound` | application, api | `@RestController`, `@RabbitListener` |
| **adapter.outbound** | `.adapter.outbound` | domain ports | `@Repository`, `@Component` |

### 1.2 Naming Conventions

| Kind | Pattern | Example |
|------|---------|---------|
| Public port | `{Aggregate}CommandPort` / `{Aggregate}QueryPort` | `OrderCommandPort` |
| Domain repository port | `{Aggregate}Repository` | `OrderRepository` |
| Application handler | `{Verb}{Noun}Handler` | `ConfirmOrderHandler` |
| Inbound adapter | `{Name}Controller`, `{Name}Listener` | `ImportOrderController` |
| Outbound adapter | `{Name}Adapter`, `{Name}JpaRepository` | `OrderRepositoryAdapter` |
| Domain event | `{Noun}{PastTense}Event` | `OrderConfirmedEvent` |
| Integration command | `{Noun}Command` | `ImportOrderCommand` |
| Request DTO | `{Name}RequestDto` | `ImportOrderRequestDto` |
| Response DTO | `{Name}ResponseDto` | `ImportAcceptedResponseDto` |

### 1.3 What This Document Contains

- Package trees and class inventories  
- Interface **contracts** (method signatures, no bodies)  
- Responsibility description per class  
- **No** implementation, **no** JPA mappings, **no** Spring config code  

---

## 2. Maven Module Structure

```text
marketplace-aggregator/
├── pom.xml                          # parent BOM, dependencyManagement, plugins
├── oms-shared-kernel/
│   └── pom.xml
├── oms-platform/
│   └── pom.xml
├── oms-catalog/
│   └── pom.xml
├── oms-order/
│   └── pom.xml
├── oms-inventory/
│   └── pom.xml
├── oms-fulfillment/
│   └── pom.xml
├── oms-integration-marketplace/
│   └── pom.xml
├── oms-integration-downstream/
│   └── pom.xml
├── oms-analytics/
│   └── pom.xml
├── oms-application/
│   └── pom.xml
├── Dockerfile
└── docker-compose.yml
```

### 2.1 Parent POM Responsibilities

| Concern | Owner |
|---------|-------|
| Java 21 compiler | parent `pom.xml` |
| Spring Boot BOM import | parent |
| Shared dependency versions (Flyway, MapStruct, ArchUnit) | parent |
| `maven-compiler-plugin` annotation processors | parent |
| `archunit` test dependency (optional) | parent |

### 2.2 Module Packaging

| Module | Packaging | Runnable |
|--------|-----------|----------|
| `oms-shared-kernel` | jar | no |
| `oms-platform` … `oms-analytics` | jar | no |
| `oms-application` | jar (boot) | **yes** |

---

## 3. Module Dependency Graph

```text
oms-application
  └── oms-platform
  └── oms-catalog
  └── oms-order
  └── oms-inventory
  └── oms-fulfillment
  └── oms-integration-marketplace
  └── oms-integration-downstream
  └── oms-analytics

oms-order
  └── oms-shared-kernel
  └── oms-catalog (api package only)

oms-inventory
  └── oms-shared-kernel
  └── oms-catalog (api package only)

oms-fulfillment
  └── oms-shared-kernel
  └── oms-order (api package only)

oms-integration-marketplace
  └── oms-shared-kernel
  └── oms-order (api)
  └── oms-catalog (api)
  └── oms-inventory (api)

oms-integration-downstream
  └── oms-shared-kernel

oms-analytics
  └── oms-shared-kernel

oms-platform
  └── oms-shared-kernel

oms-catalog
  └── oms-shared-kernel
```

---

## 4. oms-shared-kernel

**Responsibility:** Framework-agnostic shared types, event envelope, errors. No Spring dependency.

### 4.1 Package Structure

```text
com.company.oms.shared
├── domain
│   ├── id/
│   ├── money/
│   ├── channel/
│   └── time/
├── event/
├── exception/
├── messaging/
└── util/
```

### 4.2 Domain Value Types

| Class | Responsibility |
|-------|----------------|
| `OrderId` | Type-safe UUID wrapper for order aggregate |
| `ImportId` | Import / integration message identifier |
| `SkuId` | SKU identifier |
| `ProductId` | Product identifier |
| `CorrelationId` | End-to-end trace id |
| `MessageId` | RabbitMQ message / outbox event id |
| `Money` | Amount + currency; arithmetic without float |
| `Channel` | Enum: `SHOPEE`, `LAZADA`, `TIKTOK`, `WEBSITE` |
| `OrderKey` | Value object: `channel:accountId:externalOrderId` |

### 4.3 Event Infrastructure

| Class | Responsibility |
|-------|----------------|
| `DomainEvent` | Marker interface for all domain events |
| `EventEnvelope<T>` | Wrapper: messageId, type, correlationId, payload, occurredAt |
| `EventTypes` | String constants: `ImportOrderCommand.v1`, `order.confirmed.v1` |
| `IntegrationCommand` | Marker for ingest commands |

### 4.4 Exceptions

| Class | Responsibility |
|-------|----------------|
| `DomainException` | Base unchecked domain error |
| `OptimisticLockException` | Version conflict on aggregate update |
| `DuplicateImportException` | Business key collision |
| `ErrorCode` | Enum: `SKU_NOT_FOUND`, `VALIDATION_ERROR`, `UNAUTHORIZED` |
| `BusinessException` | Carries `ErrorCode` + message |

### 4.5 Messaging

| Class | Responsibility |
|-------|----------------|
| `MessageHeaders` | Constants: `X_CORRELATION_ID`, `X_IMPORT_ID`, `X_ORDER_KEY` |
| `RoutingKeys` | Constants for RabbitMQ routing keys |

---

## 5. oms-platform

**Responsibility:** Cross-cutting infrastructure — security, outbox, messaging config, observability, global web concerns.

### 5.1 Package Structure

```text
com.company.oms.platform
├── config/
├── security/
├── web/
├── outbox/
├── messaging/
├── observability/
└── scheduling/
```

### 5.2 Interfaces

```java
// outbox/OutboxRepository.java — domain port for outbox persistence
public interface OutboxRepository {
    void save(OutboxEntry entry);
    List<OutboxEntry> findUnsent(int batchSize);
    void markSent(MessageId id, Instant sentAt);
    void markFailed(MessageId id, String error);
}

// outbox/OutboxPublisherPort.java — publish to broker
public interface OutboxPublisherPort {
    void publish(OutboxEntry entry);
}

// security/ApiClientResolver.java
public interface ApiClientResolver {
    Optional<ApiClientContext> resolve(String apiKeyHash);
}

// messaging/EventPublisherPort.java — generic internal publish (used by outbox)
public interface EventPublisherPort {
    void publish(String exchange, String routingKey, EventEnvelope<?> envelope);
}

// observability/CorrelationIdProvider.java
public interface CorrelationIdProvider {
    CorrelationId current();
    void set(CorrelationId id);
    void clear();
}
```

### 5.3 Services (Application / Infrastructure)

| Class | Responsibility |
|-------|----------------|
| `OutboxPoller` | Scheduled: fetch unsent outbox, publish, mark sent |
| `OutboxService` | Create outbox entries (called by other modules via port) |
| `ProcessedEventService` | Consumer idempotency: `processed_event` table |
| `CorrelationIdFilter` | HTTP filter: read/set `X-Correlation-Id`, MDC |
| `ApiKeyAuthFilter` | Authenticate API key, populate security context |
| `ScopeAuthorizationManager` | Authorize `@PreAuthorize` scope checks |
| `GlobalExceptionHandler` | Map exceptions → RFC 7807 Problem Details |
| `MdcLoggingInterceptor` | Enrich logs for HTTP and AMQP |

### 5.4 Repositories

| Class | Layer | Responsibility |
|-------|-------|----------------|
| `OutboxRepository` | port | Outbox persistence contract |
| `OutboxJpaRepository` | adapter | Spring Data JPA for `platform.outbox` |
| `OutboxRepositoryAdapter` | adapter | Implements `OutboxRepository` |
| `ProcessedEventJpaRepository` | adapter | `platform.processed_event` |
| `ApiClientJpaRepository` | adapter | `platform.api_client` |
| `ShedLockRepository` | adapter | `platform.shedlock` (or JDBC template) |

### 5.5 Domain / Config Models

| Class | Responsibility |
|-------|----------------|
| `OutboxEntry` | Domain model for outbox row |
| `ApiClientContext` | Resolved client: id, name, scopes |
| `ApiClient` | Entity mapping `platform.api_client` |

### 5.6 DTOs

| Class | Responsibility |
|-------|----------------|
| `ProblemDetailDto` | Standard error response body |
| `FieldErrorDto` | Validation field error |

### 5.7 Config Classes (inventory only)

| Class | Responsibility |
|-------|----------------|
| `RabbitMqConfig` | Exchanges, queues, bindings beans |
| `RedisConfig` | Redis connection, template |
| `SecurityConfig` | Filter chain, scope rules |
| `JacksonConfig` | JSON serialization (Money, UUID) |
| `SchedulingConfig` | `@EnableScheduling` + ShedLock |
| `ObservabilityConfig` | Micrometer, tracing hooks |

---

## 6. oms-catalog

**Responsibility:** Product master, SKU, channel listing map. Upstream to order and inventory.

### 6.1 Package Structure

```text
com.company.oms.catalog
├── api/
│   └── dto/
├── domain/
│   ├── model/
│   ├── repository/
│   └── service/
├── application/
│   ├── command/
│   └── query/
└── adapter/
    ├── inbound/
    └── outbound/
```

### 6.2 Public API — Interfaces

```java
// api/CatalogQueryPort.java — PUBLIC: other modules call this
public interface CatalogQueryPort {
    Optional<SkuDto> findBySkuCode(String skuCode);
    Map<String, SkuDto> findBySkuCodes(Collection<String> skuCodes);
    Optional<ChannelListingDto> findListing(Channel channel, UUID marketplaceAccountId, String externalListingId);
    List<ChannelListingDto> findListingsBySkuId(SkuId skuId);
}

// api/CatalogCommandPort.java
public interface CatalogCommandPort {
    SkuId createSku(CreateSkuCommand command);
    void mapChannelListing(MapChannelListingCommand command);
}
```

### 6.3 Domain

| Class | Type | Responsibility |
|-------|------|----------------|
| `Product` | Aggregate (light) | Product master root |
| `Sku` | Entity | Sellable unit; `version` for optimistic lock |
| `ChannelListing` | Entity | SKU ↔ marketplace listing map |
| `ProductRepository` | Port | `findById`, `save` |
| `SkuRepository` | Port | `findByCode`, `findByCodes`, `save` |
| `ChannelListingRepository` | Port | Listing lookups |
| `CatalogDomainService` | Service | Cross-entity rules (deactivate product cascades) |

### 6.4 Application Services / Handlers

| Class | Responsibility |
|-------|----------------|
| `CatalogQueryService` | Implements `CatalogQueryPort`; orchestrates reads |
| `CatalogCommandService` | Implements `CatalogCommandPort` |
| `ResolveSkusHandler` | Batch SKU resolution for import pipeline |

### 6.5 Repositories (Adapters)

| Class | Responsibility |
|-------|----------------|
| `ProductJpaEntity` | JPA mapping `catalog.product` |
| `SkuJpaEntity` | JPA mapping `catalog.sku` |
| `ChannelListingJpaEntity` | JPA mapping `catalog.channel_listing` |
| `SkuJpaRepository` | Spring Data interface |
| `SkuRepositoryAdapter` | Implements `SkuRepository` |

### 6.6 API DTOs

| Class | Responsibility |
|-------|----------------|
| `SkuDto` | `skuId`, `skuCode`, `productName`, `active` |
| `ChannelListingDto` | `listingId`, `externalListingId`, `skuId`, `channel` |
| `CreateSkuCommand` | Command for new SKU |
| `MapChannelListingCommand` | Command to link SKU to listing |

### 6.7 Domain Events

| Class | Responsibility |
|-------|----------------|
| `SkuCreatedEvent` | Published when SKU created |
| `ChannelListingMappedEvent` | Published when listing mapped |

### 6.8 Inbound Adapters

| Class | Responsibility |
|-------|----------------|
| `OpsCatalogController` | Ops REST: search SKUs, manage listings |

---

## 7. oms-order

**Responsibility:** Canonical order lifecycle, aggregate root, confirmation saga, order queries.

### 7.1 Package Structure

```text
com.company.oms.order
├── api/
│   └── dto/
├── domain/
│   ├── model/
│   ├── event/
│   ├── repository/
│   └── service/
├── application/
│   ├── command/
│   ├── query/
│   └── saga/
└── adapter/
    ├── inbound/
    │   ├── rest/
    │   └── messaging/
    └── outbound/
        ├── persistence/
        ├── messaging/
        └── catalog/
```

### 7.2 Public API — Interfaces

```java
// api/OrderCommandPort.java
public interface OrderCommandPort {
    OrderId receiveOrder(CreateOrderCommand command);
    void confirmOrder(ConfirmOrderCommand command);
    void cancelOrder(CancelOrderCommand command);
    void markShipped(MarkShippedCommand command);
}

// api/OrderQueryPort.java
public interface OrderQueryPort {
    Optional<OrderDetailDto> findById(OrderId id);
    Optional<OrderDetailDto> findByChannelReference(Channel channel, UUID marketplaceAccountId, String externalOrderId);
    Page<OrderSummaryDto> search(OrderSearchCriteria criteria, Pageable pageable);
    boolean existsByChannelReference(Channel channel, UUID marketplaceAccountId, String externalOrderId);
}
```

### 7.3 Domain Model

| Class | Type | Responsibility |
|-------|------|----------------|
| `Order` | **Aggregate root** | State machine, invariants, `version` |
| `OrderLine` | Entity (child) | Line items; immutable price snapshots |
| `OrderStatus` | Enum | `RECEIVED`, `CONFIRMING`, `CONFIRMED`, `CANCELLED`, … |
| `ChannelReference` | Value object | channel + account + externalOrderId |
| `BuyerSnapshot` | Value object | Buyer at order time |
| `ShippingAddress` | Value object | Normalized address |
| `PaymentSnapshot` | Value object | Payment at order time |
| `OrderRepository` | Port | `save`, `findById`, `findByChannelReference` |
| `OrderDomainService` | Domain service | State transition validation rules |

### 7.4 Domain Events

| Class | `EventTypes` constant | Responsibility |
|-------|----------------------|----------------|
| `OrderReceivedEvent` | `order.received.v1` | Order persisted as RECEIVED |
| `OrderConfirmedEvent` | `order.confirmed.v1` | Saga completed successfully |
| `OrderCancelledEvent` | `order.cancelled.v1` | Cancelled / compensation |
| `OrderShippedEvent` | `order.shipped.v1` | Shipment recorded on order |

Each implements `DomainEvent` with: `orderId`, `occurredAt`, `correlationId`, payload fields.

### 7.5 Application — Handlers & Saga

| Class | Responsibility |
|-------|----------------|
| `ReceiveOrderHandler` | Execute `CreateOrderCommand`; persist RECEIVED; emit `OrderReceivedEvent` |
| `ConfirmOrderHandler` | Transition to CONFIRMED; optimistic lock check |
| `CancelOrderHandler` | Transition to CANCELLED; emit `OrderCancelledEvent` |
| `MarkShippedHandler` | Update status SHIPPED |
| `SearchOrdersHandler` | Query for ops UI |
| `OrderConfirmationSaga` | Orchestrate: confirm → call `InventoryCommandPort.reserve` → confirm or cancel |
| `OrderImportProcessor` | **Consumer entry:** business validation delegate, mapping, invoke `ReceiveOrderHandler`, start saga |

### 7.6 Application — Commands (api/dto)

| Class | Responsibility |
|-------|----------------|
| `CreateOrderCommand` | Canonical create from mapped import |
| `ConfirmOrderCommand` | `orderId`, `expectedVersion`, `actor` |
| `CancelOrderCommand` | `orderId`, `reason`, `actor` |
| `MarkShippedCommand` | `orderId`, shipment reference |
| `OrderLineCommand` | Single line: `skuId`, `skuCode`, `quantity`, `unitPrice` |

### 7.7 Repositories

| Class | Layer | Responsibility |
|-------|-------|----------------|
| `OrderRepository` | domain port | Aggregate persistence |
| `OrderJpaEntity` | adapter | Maps `order.orders` |
| `OrderLineJpaEntity` | adapter | Maps `order.order_lines` |
| `OrderEventJpaEntity` | adapter | Maps `order.order_events` (audit) |
| `OrderJpaRepository` | adapter | Spring Data |
| `OrderRepositoryAdapter` | adapter | Implements `OrderRepository`; JDBC batch for lines |

### 7.8 Query DTOs

| Class | Responsibility |
|-------|----------------|
| `OrderDetailDto` | Full order + lines for ops |
| `OrderSummaryDto` | List view: id, channel, status, total, dates |
| `OrderSearchCriteria` | Filter: channel, status, date range, skuCode, externalOrderId |
| `OrderLineDto` | Line in detail view |

### 7.9 Inbound Adapters

| Class | Responsibility |
|-------|----------------|
| `OpsOrderController` | Ops REST: search, detail, manual cancel |
| `OrderImportProcessListener` | RabbitMQ: consume `oms.order.process-{shard}` |
| `OrderEventListener` | Consume `order.*` events for internal reactions |

### 7.10 Outbound Adapters

| Class | Responsibility |
|-------|----------------|
| `OrderRepositoryAdapter` | JPA + JDBC batch insert for lines |
| `OrderOutboxAdapter` | Write domain events to `platform.outbox` |
| `CatalogClientAdapter` | Delegates to `CatalogQueryPort` |

---

## 8. oms-inventory

**Responsibility:** Stock positions, reservations, ATP, inventory ledger.

### 8.1 Package Structure

```text
com.company.oms.inventory
├── api/
├── domain/
├── application/
└── adapter/
```

### 8.2 Public API — Interfaces

```java
// api/InventoryCommandPort.java
public interface InventoryCommandPort {
    ReservationResult reserve(ReserveStockCommand command);
    void release(ReleaseStockCommand command);
    void commitReservation(CommitReservationCommand command);
    void adjust(AdjustStockCommand command);
}

// api/InventoryQueryPort.java
public interface InventoryQueryPort {
    Optional<StockPositionDto> findBySkuAndWarehouse(SkuId skuId, UUID warehouseId);
    int availableToPromise(SkuId skuId, UUID warehouseId);
}
```

### 8.3 Domain Model

| Class | Type | Responsibility |
|-------|------|----------------|
| `StockPosition` | **Aggregate root** | `onHand`, `reserved`, `safetyStock`, `version` |
| `Reservation` | Entity | Tied to order line; lifecycle ACTIVE→COMMITTED/RELEASED |
| `InventoryLedgerEntry` | Entity (append) | Audit movement |
| `Warehouse` | Entity | Warehouse master |
| `StockPositionRepository` | Port | Load/save aggregate |
| `ReservationRepository` | Port | Reservation CRUD |
| `InventoryDomainService` | Service | ATP calculation, reservation rules |

### 8.4 Domain Events

| Class | Constant | Responsibility |
|-------|----------|----------------|
| `InventoryReservedEvent` | `inventory.reserved.v1` | Reservation success |
| `InventoryReleasedEvent` | `inventory.released.v1` | Reservation released |
| `StockLevelChangedEvent` | `inventory.stock-changed.v1` | ATP changed; triggers marketplace publish |

### 8.5 Application

| Class | Responsibility |
|-------|----------------|
| `ReserveStockHandler` | Reserve with Redis lock + optimistic lock |
| `ReleaseStockHandler` | Release on cancel |
| `CommitReservationHandler` | Commit on ship |
| `AdjustStockHandler` | Manual / receipt adjustment |
| `InventoryQueryService` | Implements `InventoryQueryPort` |

### 8.6 Commands & DTOs

| Class | Responsibility |
|-------|----------------|
| `ReserveStockCommand` | `orderId`, lines: `skuId`, `quantity`, `orderLineId` |
| `ReleaseStockCommand` | `orderId`, `reason` |
| `CommitReservationCommand` | `orderId`, `shipmentId` |
| `AdjustStockCommand` | `skuId`, `warehouseId`, `delta`, `reasonCode` |
| `ReservationResult` | `success`, `failedSkuId`, `reason` |
| `StockPositionDto` | Read model for queries |

### 8.7 Repositories

| Class | Responsibility |
|-------|----------------|
| `StockPositionRepository` | Domain port |
| `StockPositionJpaEntity` | JPA `inventory.stock_position` |
| `ReservationJpaEntity` | JPA `inventory.reservation` |
| `InventoryLedgerJpaEntity` | JPA `inventory.inventory_ledger` |
| `StockPositionRepositoryAdapter` | Implements port |

### 8.8 Outbound Adapters

| Class | Responsibility |
|-------|----------------|
| `StockLockRedisAdapter` | Distributed lock per `stockPositionId` |
| `InventoryOutboxAdapter` | Publish inventory domain events |

### 8.9 Inbound Adapters

| Class | Responsibility |
|-------|----------------|
| `InventoryEventListener` | React to `order.cancelled` → release stock |
| `OpsInventoryController` | Ops: view stock, manual adjust |

---

## 9. oms-fulfillment

**Responsibility:** Fulfillment orders, shipments, WMS bridge (Phase 2 depth).

### 9.1 Public API — Interfaces

```java
// api/FulfillmentCommandPort.java
public interface FulfillmentCommandPort {
    FulfillmentOrderId createFromOrder(CreateFulfillmentCommand command);
    void recordShipment(RecordShipmentCommand command);
}

// api/FulfillmentQueryPort.java
public interface FulfillmentQueryPort {
    Optional<FulfillmentOrderDto> findByOrderId(OrderId orderId);
}
```

### 9.2 Domain

| Class | Responsibility |
|-------|----------------|
| `FulfillmentOrder` | Aggregate: warehouse work unit |
| `FulfillmentLine` | Child: lines to pick |
| `Shipment` | Aggregate child: carrier, tracking |
| `ShipmentLine` | Package line qty |
| `FulfillmentOrderRepository` | Port |

### 9.3 Domain Events

| Class | Responsibility |
|-------|----------------|
| `FulfillmentOrderCreatedEvent` | Fulfillment order created |
| `ShipmentCreatedEvent` | Tracking recorded |

### 9.4 Application

| Class | Responsibility |
|-------|----------------|
| `CreateFulfillmentHandler` | On `OrderConfirmedEvent` |
| `RecordShipmentHandler` | Update shipment; notify order module |

### 9.5 DTOs

| Class | Responsibility |
|-------|----------------|
| `CreateFulfillmentCommand` | `orderId`, `warehouseId` |
| `RecordShipmentCommand` | `trackingNumber`, `carrierCode`, lines |
| `FulfillmentOrderDto` | Query response |

---

## 10. oms-integration-marketplace

**Responsibility:** Order import REST API, ingest pipeline, ACL mapping, marketplace adapters, import status.

### 10.1 Package Structure

```text
com.company.oms.integration
├── api/                          # optional external contracts
├── import/                       # ORDER IMPORT PIPELINE (primary)
│   ├── api/dto/
│   ├── application/
│   ├── domain/
│   └── adapter/
│       ├── inbound/rest/
│       ├── inbound/messaging/
│       └── outbound/
├── marketplace/                  # Shopee/Lazada/TikTok
│   ├── acl/
│   ├── application/
│   └── adapter/
└── shared/
    ├── domain/
    └── adapter/
```

### 10.2 Import — Public REST Surface

| Class | Responsibility |
|-------|----------------|
| `ImportOrderController` | `POST /api/v1/orders/import`, `GET .../imports/{id}` |
| `BatchImportController` | `POST /api/v1/orders/import/batch` |
| `OpsImportController` | Replay, DLQ ops endpoints |

### 10.3 Import — Application Services

| Class | Responsibility |
|-------|----------------|
| `ImportAcceptanceService` | Zone A: idempotency, persist ACCEPTED, create outbox, return 202 |
| `ImportStatusQueryService` | Poll import status from `integration_message` |
| `ImportAcceptedDispatcher` | Consumer hop 1: forward to hash shard |
| `ImportBusinessValidator` | Stage 8: account, SKU, totals, channel rules |
| `ImportDuplicateDetector` | Stage 9: messageId + business key dedup |
| `OrderImportMapper` | Stage 10: DTO → `CreateOrderCommand` |
| `BatchImportService` | Batch: staging, chunk, parallel validate |
| `BatchImportSplitterJob` | Scheduled: process staging chunks |
| `ImportReplayService` | Ops: manual replay |
| `StaleImportReconciliationJob` | Scheduled: republish stuck ACCEPTED |

### 10.4 Import — Domain

| Class | Responsibility |
|-------|----------------|
| `IntegrationMessage` | Aggregate (light): import record, status machine |
| `ImportStatus` | Enum: `ACCEPTED`, `PROCESSING`, `COMPLETED`, `FAILED`, `REJECTED`, `DUPLICATE` |
| `IntegrationMessageRepository` | Port: `save`, `findById`, `updateStatus` |
| `IdempotencyStore` | Port: Redis idempotency (API + consumer) |

### 10.5 Import — ACL / Mapping

| Class | Responsibility |
|-------|----------------|
| `ChannelOrderTranslator` | Strategy interface per channel |
| `ShopeeOrderTranslator` | Shopee-specific field mapping |
| `LazadaOrderTranslator` | Lazada mapping |
| `TikTokOrderTranslator` | TikTok mapping |
| `WebsiteOrderTranslator` | Company website mapping |
| `ChannelTranslatorRegistry` | Resolve translator by `Channel` |

### 10.6 Import — Inbound Messaging

| Class | Responsibility |
|-------|----------------|
| `ImportAcceptedListener` | Consume `oms.import.accepted` |
| `ImportRetryListener` | Handle delay queue republication |

### 10.7 Import — Outbound Adapters

| Class | Responsibility |
|-------|----------------|
| `IntegrationMessageJpaEntity` | `integration.integration_message` |
| `IntegrationMessageRepositoryAdapter` | Implements repository port |
| `IdempotencyRedisAdapter` | Implements `IdempotencyStore` |
| `ImportOutboxAdapter` | Create outbox entries for `ImportOrderCommand` |
| `ImportResponseCacheAdapter` | Cache 202 response for idempotency replay |

### 10.8 Import — Request / Response DTOs

| Class | Responsibility |
|-------|----------------|
| `ImportOrderRequestDto` | REST body: channel, externalOrderId, lines, buyer, address |
| `ImportOrderLineRequestDto` | Line: skuCode, quantity, unitPrice |
| `BuyerRequestDto` | name, phone, email |
| `ShippingAddressRequestDto` | address fields |
| `PaymentRequestDto` | method, paidAmount |
| `ImportAcceptedResponseDto` | 202: importId, status, statusUrl, correlationId |
| `ImportStatusResponseDto` | Poll: status, orderId, errors |
| `BatchImportRequestDto` | Wrapper: list of orders or batch metadata |
| `BatchImportAcceptedResponseDto` | 202: batchId, statusUrl |
| `BatchImportStatusResponseDto` | successCount, errorCount |

### 10.9 Import — Messaging DTOs / Commands

| Class | Responsibility |
|-------|----------------|
| `ImportOrderCommand` | Envelope payload for `ImportOrderCommand.v1` |
| `ProcessOrderCommand` | Shard processing command |
| `ImportOrderCommandMapper` | Map accepted record → AMQP envelope |

### 10.10 Import — Domain Events (Integration)

| Class | Responsibility |
|-------|----------------|
| `ImportCompletedEvent` | `import.completed.v1` — import pipeline done |
| `ImportFailedEvent` | `import.failed.v1` — permanent failure |
| `BulkImportCompletedEvent` | Batch chunk finished |

### 10.11 Marketplace Submodule (Outbound Sync)

| Class | Responsibility |
|-------|----------------|
| `MarketplaceAccountRepository` | Account credentials ref |
| `SyncOutboxRepository` | `integration.sync_outbox` |
| `ShopeeApiClient` | HTTP port to Shopee |
| `LazadaApiClient` | HTTP port to Lazada |
| `TikTokApiClient` | HTTP port to TikTok |
| `PublishStockHandler` | On `StockLevelChangedEvent` |
| `PublishOrderStatusHandler` | On `OrderShippedEvent` |
| `StockPublishDebouncer` | Redis debounce before API call |
| `IntegrationOutboundListener` | Consume `oms.integration.outbound` |

### 10.12 Marketplace — Webhook (Future / Parallel)

| Class | Responsibility |
|-------|----------------|
| `ShopeeWebhookController` | Webhook ingress (reuses `ImportAcceptanceService`) |
| `WebhookSignatureVerifier` | HMAC validation port |

---

## 11. oms-integration-downstream

**Responsibility:** ERP, CRM, BI adapters — consume domain events, no core domain.

### 11.1 Package Structure

```text
com.company.oms.integration.downstream
├── erp/
├── crm/
├── bi/
└── shared/
```

### 11.2 Interfaces

```java
// erp/ErpOrderPublisherPort.java
public interface ErpOrderPublisherPort {
    void publishOrderConfirmed(ErpOrderPayload payload);
}

// crm/CrmCustomerSyncPort.java
public interface CrmCustomerSyncPort {
    void upsertBuyer(CrmBuyerPayload payload);
}
```

### 11.3 Services

| Class | Responsibility |
|-------|----------------|
| `ErpOrderEventListener` | On `order.confirmed.v1` → map → ERP |
| `CrmOrderEventListener` | On `order.confirmed.v1` → upsert buyer |
| `BiEventForwarder` | Forward events to analytics queue / HTTP |
| `ErpPayloadMapper` | Order → ERP format |
| `DownstreamRetryHandler` | Retry policy for external HTTP |

### 11.4 DTOs

| Class | Responsibility |
|-------|----------------|
| `ErpOrderPayload` | ERP-specific order snapshot |
| `CrmBuyerPayload` | CRM buyer + order history ref |

---

## 12. oms-analytics

**Responsibility:** CQRS read models, projections, reporting queries.

### 12.1 Package Structure

```text
com.company.oms.analytics
├── api/
├── application/
├── domain/
└── adapter/
```

### 12.2 Public API

```java
// api/AnalyticsQueryPort.java
public interface AnalyticsQueryPort {
    Page<OrderFactDto> searchOrderFacts(OrderFactSearchCriteria criteria, Pageable pageable);
    List<ChannelDailySummaryDto> getChannelSummary(LocalDate from, LocalDate to);
}
```

### 12.3 Application

| Class | Responsibility |
|-------|----------------|
| `OrderFactProjectionHandler` | On `order.*` → upsert `analytics.order_fact` |
| `DailyChannelSummaryProjector` | Aggregate nightly summaries |
| `InventorySnapshotJob` | Scheduled point-in-time snapshot |
| `AnalyticsQueryService` | Implements `AnalyticsQueryPort` |

### 12.4 Domain / Repositories

| Class | Responsibility |
|-------|----------------|
| `OrderFact` | Read model entity |
| `OrderFactRepository` | Port |
| `DailyChannelSummaryRepository` | Port |
| `OrderFactJpaEntity` | Adapter |

### 12.5 DTOs

| Class | Responsibility |
|-------|----------------|
| `OrderFactDto` | Denormalized order for BI search |
| `ChannelDailySummaryDto` | Daily aggregates |
| `OrderFactSearchCriteria` | Search filters |

### 12.6 Inbound

| Class | Responsibility |
|-------|----------------|
| `AnalyticsProjectionListener` | Consume `oms.analytics.projection` |
| `OpsReportController` | Ops reporting REST |

---

## 13. oms-application

**Responsibility:** Bootstrap only — wire modules, no business logic.

### 13.1 Package Structure

```text
com.company.oms
├── OmsApplication.java
└── config/
    ├── ModuleConfiguration.java
    └── ComponentScanConfig.java
```

### 13.2 Classes

| Class | Responsibility |
|-------|----------------|
| `OmsApplication` | `@SpringBootApplication`; `main()` |
| `ModuleConfiguration` | Explicit `@Import` if needed |
| `ComponentScanConfig` | Scan roots: `com.company.oms.*` |

### 13.3 Resources

```text
oms-application/src/main/resources/
├── application.yml
├── application-local.yml
├── application-prod.yml
├── logback-spring.xml
└── db/migration/               # Flyway aggregator or per-module classpath
```

**Rule:** No domain classes in `oms-application`.

---

## 14. Cross-Module Port Matrix

| Consumer module | Port used | Provider module |
|-----------------|-----------|-----------------|
| `integration-marketplace` | `OrderCommandPort` | `order` |
| `integration-marketplace` | `OrderQueryPort` | `order` |
| `integration-marketplace` | `CatalogQueryPort` | `catalog` |
| `integration-marketplace` | `InventoryCommandPort` | `inventory` (via saga in order) |
| `order` | `CatalogQueryPort` | `catalog` |
| `order` | `InventoryCommandPort` | `inventory` |
| `fulfillment` | `OrderQueryPort` | `order` |
| `fulfillment` | `OrderCommandPort` | `order` (mark shipped) |
| `inventory` | — | events only from order |
| `analytics` | — | events only |
| `integration-downstream` | — | events only |
| All writers | `OutboxRepository` (platform) | `platform` |

**Wiring:** Provider module exposes `@Service` implementing port; Spring injects interface in consumer.

---

## 15. Layer Responsibility Summary

### 15.1 api package (Public Ports + DTOs)

| Responsibility | |
|----------------|--|
| Define **contracts** other modules may call | |
| DTOs are **stable** public data shapes | |
| No Spring, no JPA, no framework imports | |
| Versioned alongside module | |

### 15.2 domain package

| Responsibility | |
|----------------|--|
| Business rules and invariants | |
| Aggregate behaviour (methods on `Order`, `StockPosition`) | |
| Repository **ports** (interfaces) | |
| Domain events (past tense facts) | |
| **No** knowledge of HTTP, RabbitMQ, SQL | |

### 15.3 application package

| Responsibility | |
|----------------|--|
| Use case orchestration (handlers) | |
| Transaction boundaries (`@Transactional`) | |
| Sagas and process managers | |
| Calls domain + ports | |
| **No** REST or JPA annotations | |

### 15.4 adapter.inbound

| Responsibility | |
|----------------|--|
| Translate external input → application command | |
| REST controllers, Rabbit listeners, schedulers | |
| DTO validation triggers (`@Valid`) | |
| **Thin** — delegate immediately to application | |

### 15.5 adapter.outbound

| Responsibility | |
|----------------|--|
| Implement repository ports | |
| JPA entities, Redis, HTTP clients | |
| Map domain ↔ persistence | |
| Outbox / event publish adapters | |

---

## Appendix A — Order Import Pipeline Class Map

| Pipeline stage | Primary classes |
|----------------|-----------------|
| Request validation | `RequestValidationFilter` (platform) |
| Authentication | `ApiKeyAuthFilter` (platform) |
| Authorization | `ScopeAuthorizationManager` (platform) |
| DTO validation | `ImportOrderRequestDto` + validators (integration) |
| API duplicate | `ImportAcceptanceService`, `IdempotencyRedisAdapter` |
| Queue publish | `ImportOutboxAdapter`, `OutboxPoller` (platform) |
| Queue consume | `ImportAcceptedListener`, `OrderImportProcessListener` (order) |
| Business validation | `ImportBusinessValidator` (integration) |
| Consumer duplicate | `ImportDuplicateDetector` (integration) |
| Mapping | `OrderImportMapper`, `ChannelOrderTranslator` (integration) |
| JDBC batch insert | `OrderRepositoryAdapter` (order) |
| Status tracking | `IntegrationMessageRepository`, `ImportStatusQueryService` |
| Saga | `OrderConfirmationSaga` (order) |
| Logging | `CorrelationIdFilter`, `MdcLoggingInterceptor` (platform) |
| Metrics | Micrometer counters in handlers (platform config) |

---

## Appendix B — Event Catalog (All Modules)

| Event class | Module | Routing key |
|-------------|--------|-------------|
| `ImportOrderCommand` | integration | `import.order.accepted` |
| `ProcessOrderCommand` | integration | `{orderKey}` hash |
| `ImportCompletedEvent` | integration | `import.completed.v1` |
| `ImportFailedEvent` | integration | `import.failed.v1` |
| `OrderReceivedEvent` | order | `order.received.v1` |
| `OrderConfirmedEvent` | order | `order.confirmed.v1` |
| `OrderCancelledEvent` | order | `order.cancelled.v1` |
| `OrderShippedEvent` | order | `order.shipped.v1` |
| `InventoryReservedEvent` | inventory | `inventory.reserved.v1` |
| `InventoryReleasedEvent` | inventory | `inventory.released.v1` |
| `StockLevelChangedEvent` | inventory | `inventory.stock-changed.v1` |
| `FulfillmentOrderCreatedEvent` | fulfillment | `fulfillment.created.v1` |
| `ShipmentCreatedEvent` | fulfillment | `fulfillment.shipment.v1` |
| `BulkImportCompletedEvent` | integration | `import.bulk.completed.v1` |

---

## Appendix C — Repository Port Summary

| Port | Module | Adapter |
|------|--------|---------|
| `OrderRepository` | order | `OrderRepositoryAdapter` |
| `StockPositionRepository` | inventory | `StockPositionRepositoryAdapter` |
| `SkuRepository` | catalog | `SkuRepositoryAdapter` |
| `IntegrationMessageRepository` | integration | `IntegrationMessageRepositoryAdapter` |
| `OutboxRepository` | platform | `OutboxRepositoryAdapter` |
| `FulfillmentOrderRepository` | fulfillment | `FulfillmentOrderRepositoryAdapter` |
| `OrderFactRepository` | analytics | `OrderFactRepositoryAdapter` |
| `MarketplaceAccountRepository` | integration | `MarketplaceAccountRepositoryAdapter` |
| `IdempotencyStore` | integration | `IdempotencyRedisAdapter` |
| `StockLockPort` | inventory | `StockLockRedisAdapter` |

---

## Appendix D — Related Documents

- [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md)
- [MARKETPLACE_OMS_ORDER_IMPORT_PIPELINE.md](./MARKETPLACE_OMS_ORDER_IMPORT_PIPELINE.md)
- [MARKETPLACE_OMS_ASYNC_PROCESSING_DESIGN.md](./MARKETPLACE_OMS_ASYNC_PROCESSING_DESIGN.md)
- *Next:* Flyway V001 migrations
- *Next:* MVP implementation — Zone A (accept path)

---

## Appendix E — Open Decisions

1. **MapStruct vs manual mappers** for DTO ↔ domain (recommend MapStruct).
2. **Separate `oms-order-api` Maven submodule** now vs package-only (recommend package-only until extraction).
3. **`OrderImportProcessor` in order vs integration** (recommend order — owns persistence; integration owns validation/mapping ports called from processor).
