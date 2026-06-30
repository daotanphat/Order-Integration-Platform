# Marketplace Aggregator OMS

Central Order Management System (OMS) for multi-channel marketplace selling.

**Phase 7 (current):** Project skeleton — modular Maven monolith, infrastructure configuration, no business logic.

## Architecture

| Document | Description |
|----------|-------------|
| [MARKETPLACE_OMS_BUSINESS_ANALYSIS.md](./MARKETPLACE_OMS_BUSINESS_ANALYSIS.md) | Business requirements |
| [MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md](./MARKETPLACE_OMS_SYSTEM_ARCHITECTURE.md) | System architecture |
| [MARKETPLACE_OMS_DATABASE_DESIGN.md](./MARKETPLACE_OMS_DATABASE_DESIGN.md) | Database design |
| [MARKETPLACE_OMS_CODEBASE_DESIGN.md](./MARKETPLACE_OMS_CODEBASE_DESIGN.md) | Code structure |

## Tech Stack

- Java 21
- Spring Boot 3.4.5
- Maven (multi-module)
- PostgreSQL 16
- RabbitMQ 3.13
- Redis 7
- Docker / Docker Compose

## Module Structure

```text
marketplace-aggregator/
├── oms-shared-kernel/              Shared types (no Spring)
├── oms-platform/                   Security, RabbitMQ, JPA, Redis config
├── oms-catalog/                    Catalog bounded context (empty)
├── oms-order/                      Order bounded context (empty)
├── oms-inventory/                  Inventory bounded context (empty)
├── oms-fulfillment/                Fulfillment bounded context (empty)
├── oms-integration-marketplace/    Import API & marketplace adapters (empty)
├── oms-integration-downstream/     ERP/CRM/BI adapters (empty)
├── oms-analytics/                  Analytics projections (empty)
└── oms-application/                Spring Boot bootstrap
```

## Prerequisites

- **JDK 21** (required — set `JAVA_HOME` to a Java 21 distribution)
- Maven 3.9+
- Docker & Docker Compose (for local infrastructure)

## Quick Start

### 1. Start infrastructure

```bash
docker compose up -d
```

Services:

| Service | Port | Credentials |
|---------|------|-------------|
| PostgreSQL | 5432 | `oms_app` / `oms_app_secret` · DB `oms_db` |
| RabbitMQ | 5672, 15672 (UI) | `oms` / `oms_secret` · vhost `/oms` |
| Redis | 6379 | no password (local) |

### 2. Configure environment (optional)

```bash
cp .env.example .env
```

### 3. Build

```bash
mvn clean package
```

### 4. Run

```bash
mvn -pl oms-application spring-boot:run
```

Or run the packaged JAR:

```bash
java -jar oms-application/target/oms-application-0.1.0-SNAPSHOT.jar
```

### 5. Verify

```bash
curl http://localhost:8080/actuator/health
```

Expected: `{"status":"UP"}` when PostgreSQL, RabbitMQ, and Redis are running.

## Configuration

Main configuration: `oms-application/src/main/resources/application.yml`

| Profile | File | Purpose |
|---------|------|---------|
| `local` (default) | `application-local.yml` | Development |
| `prod` | `application-prod.yml` | Production |
| `test` | `application-test.yml` | Unit tests (infrastructure excluded) |

Environment variables use the `OMS_*` prefix — see [.env.example](./.env.example).

### PostgreSQL

- HikariCP connection pool
- Flyway migrations in `db/migration/`
- `ddl-auto: validate` (no Hibernate auto-DDL)
- Schema-per-bounded-context (`platform`, `integration`, `catalog`, `order`, …)

### RabbitMQ

Topology declared in `oms-platform` → `RabbitMqConfig`:

- **Exchanges:** `oms.ingest`, `oms.ingest.delay`, `oms.processing`, `oms.events`, `oms.dlx`
- **Queues:** import pipeline, 4 processing shards, event subscribers, DLQs, retry delay queues
- Publisher confirms enabled; consumer manual ack configured

### Redis

- Used for idempotency and distributed locks (future phases)
- Lettuce connection pool configured

## Docker Image

```bash
docker build -t oms-application:local .
```

## Development Notes

- **Virtual threads** enabled for HTTP (`spring.threads.virtual.enabled=true`)
- **No business logic** in Phase 7 — bounded context modules contain package placeholders only
- **Processing exchange** uses direct routing with shard keys (`shard.0` … `shard.3`) in the skeleton; consistent-hash exchange can be enabled in a later phase

## Order Import API (Phase 8)

Dev partner API key: `dev-api-key-change-me`

```bash
curl -X POST http://localhost:8080/api/v1/orders/import/batch \
  -H "Authorization: Bearer dev-api-key-change-me" \
  -H "Idempotency-Key: batch-001" \
  -H "Content-Type: application/json" \
  -d '{
    "orders": [{
      "channel": "SHOPEE",
      "marketplaceAccountId": "01940000-0000-7000-8000-000000000002",
      "externalOrderId": "ORD-1001",
      "currency": "SGD",
      "lines": [{ "skuCode": "SKU-001", "quantity": 1, "unitPrice": "29.9900" }],
      "buyer": { "name": "Jane Doe", "phone": "+6591234567", "email": "jane@example.com" },
      "shippingAddress": { "line1": "123 Orchard Rd", "city": "Singapore", "postalCode": "238858", "country": "SG" },
      "payment": { "method": "MARKETPLACE", "paidAmount": "29.9900" }
    }]
  }'
```

Returns `202 Accepted` with `batchId` / `importId` and `statusUrl`. Messages are written to the transactional outbox and published to RabbitMQ by `OutboxPoller` (no consumer in this phase).

| Endpoint | Method | Scope |
|----------|--------|-------|
| `/api/v1/orders/import` | POST | `orders:import` |
| `/api/v1/orders/import/batch` | POST | `orders:import:batch` |
| `/api/v1/orders/imports/{importId}` | GET | authenticated |
| `/api/v1/orders/import/batch/{batchId}` | GET | authenticated |

Required headers for POST: `Authorization`, `Idempotency-Key`, `Content-Type: application/json`

## Next Phases

1. Shared kernel value types (`OrderId`, `Money`, `Channel`, …)
2. Platform outbox + idempotency infrastructure
3. Order import Zone A (REST accept path)
4. Order import Zone B (async consumers)
5. Domain aggregates and persistence

## License

Proprietary — internal use.
