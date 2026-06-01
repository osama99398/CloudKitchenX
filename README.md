# CloudKitchenX

> **A cloud-native, microservices-based food ordering platform** built with Spring Boot 3 and Java 17.

CloudKitchenX is a fully extracted microservices platform for managing restaurants, orders, payments, delivery, and notifications. It was evolved from a modular monolith and now runs as a set of independently deployable services coordinated through an API gateway, event-driven messaging (AWS SNS/SQS via LocalStack), and a shared observability stack.

---

## Table of Contents

- [Architecture Overview](#architecture-overview)
- [Services](#services)
- [Technology Stack](#technology-stack)
- [Messaging & Event Flow](#messaging--event-flow)
- [Order Saga (Choreography)](#order-saga-choreography)
- [Security Model](#security-model)
- [Rate Limiting](#rate-limiting)
- [Observability](#observability)
- [Project Structure](#project-structure)
- [Prerequisites](#prerequisites)
- [Getting Started](#getting-started)
- [Running Individual Services](#running-individual-services)
- [API Reference](#api-reference)
- [Environment Variables](#environment-variables)
- [Testing](#testing)
- [End-to-End Saga Verification](#end-to-end-saga-verification)

---

## Architecture Overview

```
                          ┌─────────────────────────────────────────────────┐
                          │                   api-gateway                    │
                          │         :8080  (JWT auth + rate limiting)         │
                          └──────────────────────┬──────────────────────────┘
                                                 │ HTTP routing
          ┌──────────────┬──────────────┬────────┼────────────┬──────────────┬──────────────┐
          ▼              ▼              ▼        ▼            ▼              ▼              ▼
  identity-service  user-service  restaurant  order-service  payment-     delivery-    notification-
      :8081             :8082      -service      :8084       service       service        service
                                    :8083                    :8085          :8086          :8087
          │              │              │         │            │              │              │
          └──────────────┴──────────────┴────┬────┴────────────┴──────────────┴──────────────┘
                                             │
                              ┌──────────────┼──────────────┐
                              ▼              ▼              ▼
                          PostgreSQL        Redis       LocalStack
                           :5432           :6379     (SNS/SQS) :4566
```

All services connect to a shared **PostgreSQL** database (separated by table prefixes per service). **Redis** is used for gateway rate limiting and restaurant caching. **LocalStack** emulates AWS SNS/SQS for all async messaging.

---

## Services

| Service | Port | Responsibility |
|---|---|---|
| `api-gateway` | `8080` | Single entry point — JWT validation, request routing, Redis-backed rate limiting |
| `identity-service` | `8081` | User registration, JWT issuance & validation, publishes `USER_REGISTERED` events |
| `user-service` | `8082` | User profiles & address management, consumes `USER_REGISTERED` events |
| `restaurant-service` | `8083` | Restaurant, menu & inventory management; publishes restaurant events |
| `order-service` | `8084` | Order placement, event-sourced order state machine, saga orchestration, outbox |
| `payment-service` | `8085` | Payment processing, refunds; idempotency-safe; retry-based simulation |
| `delivery-service` | `8086` | Delivery agent registration, assignment, status lifecycle |
| `notification-service` | `8087` | Email/SMS notification rendering & delivery; Mailpit in dev |
| `shared-kernel` | — | Shared contracts, domain events, `ApiResponse`, `GlobalExceptionHandler`, `CorrelationContext` |

---

## Technology Stack

| Category | Technology | Version |
|---|---|---|
| Language | Java | 17 |
| Framework | Spring Boot | 3.4.6 |
| API Gateway | Spring Cloud Gateway | 2024.0.1 |
| Database | PostgreSQL | 16 |
| DB Migrations | Flyway | (managed by Spring Boot) |
| Cache / Rate Limiting | Redis + Redisson | 7.4 / 3.32.0 |
| Messaging | AWS SNS/SQS (LocalStack) | LocalStack 3.8.0 / AWS SDK v2 2.25.67 |
| Resilience | Resilience4j | 2.2.0 |
| Distributed Tracing | Zipkin + Micrometer Brave | 3.5 |
| Metrics | Prometheus | v2.54.1 |
| Dashboards | Grafana | 11.1.0 |
| Email (dev) | Mailpit | v1.20 |
| API Docs | SpringDoc OpenAPI | 2.6.0 |
| Testing | JUnit 5 + Testcontainers | 1.21.4 |
| Build | Maven (multi-module) | Wrapper included |
| Containerisation | Docker + Docker Compose | — |

---

## Messaging & Event Flow

All async communication uses **AWS SNS (fan-out) → SQS (per-consumer queue)** backed by LocalStack.

```
identity-service    ──► SNS: user-registered-events
                              └──► SQS: user-registered-events-queue         → user-service

order-service       ──► SNS: payment-requests
                              └──► SQS: payment-requests-queue               → payment-service
                    ──► SNS: payment-refund-requests
                              └──► SQS: payment-refund-requests-queue        → payment-service
                    ──► SNS: inventory-reservation-requests
                              └──► SQS: inventory-reservation-requests-queue → restaurant-service
                    ──► SNS: order-events
                              └──► SQS: order-events-queue                   → delivery-service

payment-service     ──► SNS: payment-events
                              └──► SQS: payment-events-queue                 → order-service

restaurant-service  ──► SNS: restaurant-events
                              └──► SQS: restaurant-events-queue              → order-service

delivery-service    ──► SNS: delivery-events
                              └──► SQS: delivery-events-queue                → order-service

(multiple services) ──► SQS: notification-queue                              → notification-service
```

---

## Order Saga (Choreography)

The `order-service` implements a **choreography-based distributed saga** with full compensation support.

### ✅ Happy Path

```
1. Client places order
2. order-service         → publishes PAYMENT_REQUESTED
3. payment-service       → processes payment → publishes PAYMENT_COMPLETED
4. order-service         → publishes INVENTORY_RESERVATION_REQUESTED
5. restaurant-service    → reserves inventory → publishes INVENTORY_RESERVED
6. order-service         → state transitions to RESTAURANT_CONFIRMED
```

### 🔁 Compensation Path (Inventory Failure)

```
1. Client places order
2. order-service         → publishes PAYMENT_REQUESTED
3. payment-service       → processes payment → publishes PAYMENT_COMPLETED
4. order-service         → publishes INVENTORY_RESERVATION_REQUESTED
5. restaurant-service    → reservation fails → publishes INVENTORY_RESERVATION_FAILED
6. order-service         → publishes PAYMENT_REFUND_REQUESTED
7. payment-service       → refunds → publishes PAYMENT_REFUNDED
8. order-service         → state transitions to CANCELLED
```

### Event Sourcing (Order)

The `order-service` uses an event-store with full projection/replay support:

- `OrderDomainEvent` + `OrderEventRepository` track every state transition
- `POST /api/v1/orders/{orderId}/summary/replay` rebuilds the order summary from stored events
- `GET /api/v1/orders/{orderId}/outbox` inspects pending outbox messages
- Outbox dispatch is triggerable via `POST /api/v1/platform/outbox/dispatch`

---

## Security Model

- **JWT-based authentication** — tokens issued by `identity-service`
- `api-gateway` validates every inbound JWT by calling `identity-service` via `JwtGatewayFilter`
- Downstream services use a lightweight `ForwardedIdentityFilter` — they trust the `X-User-Id` and `X-User-Role` headers forwarded by the gateway and never re-validate the JWT
- **Correlation IDs** are generated at the gateway and propagated through every service via `CorrelationIdFilter` / `CorrelationIdGatewayFilter`

---

## Rate Limiting

The gateway enforces **Redis-backed (Redisson) per-route rate limits**:

| Route | Limit | Key |
|---|---|---|
| `POST /api/v1/auth/register` | 5 req / min | client IP |
| `POST /api/v1/auth/login` | 10 req / min | client IP |
| `POST /api/v1/orders` | 20 req / min | authenticated user ID |
| Authenticated `GET /api/v1/**` | 100 req / min | authenticated user ID |

**On exhaustion**, the gateway returns:

- `HTTP 429 Too Many Requests`
- `Retry-After` header
- `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-RateLimit-Reset` headers
- JSON body: `{ "code": "RATE_LIMIT_EXCEEDED", ... }`

---

## Observability

The stack ships with a full observability baseline out of the box.

| Component | URL | Notes |
|---|---|---|
| Prometheus UI | `http://localhost:9090` | Scrapes `/actuator/prometheus` from all 8 services every 15s |
| Grafana UI | `http://localhost:3000` | Login: `admin` / `admin` |
| Zipkin UI | `http://localhost:9411` | Distributed traces across all services |
| Actuator metrics | `http://localhost:8080/api/actuator/metrics` | — |
| Prometheus endpoint | `http://localhost:8080/api/actuator/prometheus` | — |
| Actuator health | `http://localhost:8080/api/actuator/health` | — |

Grafana is pre-provisioned with:
- **Datasource:** `CloudKitchenX Prometheus`
- **Dashboard:** `CloudKitchenX Observability Overview`

### Custom Business Metrics

| Metric | Description |
|---|---|
| `cloudkitchenx_orders_placed_total` | Total orders placed |
| `cloudkitchenx_orders_failed_total` | Total failed / compensated orders |
| `cloudkitchenx_payments_succeeded_total` | Total successful payments |
| `cloudkitchenx_payments_failed_total` | Total failed payments |
| `cloudkitchenx_outbox_dispatched_total` | Total outbox messages dispatched |
| `cloudkitchenx_saga_duration_seconds_count` | Synchronous order saga duration |

---

## Project Structure

```
CloudKitchenX/
├── shared-kernel/              # Shared contracts, events, exception handling
├── identity-service/           # Auth, JWT, user registration events
├── user-service/               # User profiles & addresses
├── restaurant-service/         # Restaurants, menus, inventory
├── order-service/              # Orders, saga, event store, outbox
├── payment-service/            # Payments & refunds
├── delivery-service/           # Delivery agents & assignments
├── notification-service/       # Email/SMS notifications
├── api-gateway/                # Routing, JWT validation, rate limiting
├── infrastructure/
│   ├── localstack/init/        # SNS/SQS bootstrap scripts for LocalStack
│   └── scripts/
│       └── verify-extracted-saga.ps1
├── observability/
│   ├── prometheus/prometheus.yml
│   └── grafana/
│       ├── provisioning/       # Auto-provisioned datasource & dashboard
│       └── dashboards/
├── docker-compose.yml
└── pom.xml                     # Maven multi-module root
```

Each service follows **Hexagonal / Layered Architecture**:

```
<service>/src/main/java/
├── api/               → REST controllers
├── application/       → Application services, metrics, saga logic
├── domain/            → Domain models, repository interfaces, events
├── infrastructure/
│   ├── messaging/     → SNS publishers + SQS consumers
│   ├── persistence/   → JPA entities, Spring Data repositories
│   └── config/        → AWS, Redis, security configuration
└── security/          → JWT/identity filter
```

---

## Prerequisites

| Tool | Minimum Version |
|---|---|
| Java (JDK) | 17 |
| Maven | 3.9+ (or use `mvnw` / `mvnw.cmd`) |
| Docker Desktop | 4.x |
| Docker Compose | v2 (bundled with Docker Desktop) |

---

## Getting Started

### 1. Clone the repository

```powershell
git clone <repo-url>
Set-Location CloudKitchenX
```

### 2. Build all services

```powershell
.\mvnw.cmd clean package -DskipTests
```

### 3. Start the full stack

```powershell
docker compose up -d `
  postgres redis localstack mailpit zipkin `
  identity-service user-service restaurant-service `
  order-service payment-service delivery-service `
  notification-service api-gateway
```

### 4. Start with full observability

```powershell
docker compose up -d
```

This starts every service defined in `docker-compose.yml`, including Prometheus and Grafana.

### 5. Stop the stack

```powershell
docker compose down
```

To also remove all persistent volumes:

```powershell
docker compose down -v
```

---

## Running Individual Services

Each service can be run standalone with the Maven wrapper. The `shared-kernel` module must always be included.

```powershell
# identity-service
.\mvnw.cmd -pl shared-kernel,identity-service -am spring-boot:run -Dspring-boot.run.profiles=local

# user-service
.\mvnw.cmd -pl shared-kernel,user-service -am spring-boot:run -Dspring-boot.run.profiles=local

# restaurant-service
.\mvnw.cmd -pl shared-kernel,restaurant-service -am spring-boot:run -Dspring-boot.run.profiles=local

# order-service
.\mvnw.cmd -pl shared-kernel,order-service -am spring-boot:run -Dspring-boot.run.profiles=local

# payment-service
.\mvnw.cmd -pl shared-kernel,payment-service -am spring-boot:run -Dspring-boot.run.profiles=local

# delivery-service
.\mvnw.cmd -pl shared-kernel,delivery-service -am spring-boot:run -Dspring-boot.run.profiles=local

# notification-service
.\mvnw.cmd -pl shared-kernel,notification-service -am spring-boot:run -Dspring-boot.run.profiles=local
```

---

## API Reference

All routes are accessed through the **API Gateway** at `http://localhost:8080`.

### Auth (`identity-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | Public | Register a new user |
| `POST` | `/api/v1/auth/login` | Public | Login, returns JWT |
| `GET` | `/api/v1/auth/validate` | JWT | Validate a token |

### Users (`user-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/v1/users/{userId}` | JWT | Get user profile |
| `POST` | `/api/v1/users/{userId}/addresses` | JWT | Add a delivery address |

### Restaurants (`restaurant-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/restaurants` | JWT (Admin) | Create a restaurant |
| `GET` | `/api/v1/restaurants/{restaurantId}` | JWT | Get restaurant details |
| `POST` | `/api/v1/restaurants/{restaurantId}/menu-items` | JWT (Admin) | Add a menu item |
| `POST` | `/api/v1/restaurants/{restaurantId}/inventory-items` | JWT (Admin) | Add an inventory item |
| `GET` | `/api/v1/restaurants/{restaurantId}/inventory-items/{inventoryItemId}` | JWT | Get inventory item |
| `POST` | `/api/v1/restaurants/{restaurantId}/inventory-items/{inventoryItemId}/adjustments` | JWT (Admin) | Adjust stock level |

### Orders (`order-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/orders` | JWT | Place a new order |
| `GET` | `/api/v1/orders/{orderId}` | JWT | Get order details |
| `GET` | `/api/v1/orders/{orderId}/timeline` | JWT | Get full event timeline |
| `GET` | `/api/v1/orders/{orderId}/summary` | JWT | Get projected order summary |
| `POST` | `/api/v1/orders/{orderId}/summary/replay` | JWT | Replay summary from event store |
| `GET` | `/api/v1/orders/{orderId}/outbox` | JWT | Inspect outbox messages for order |

### Payments (`payment-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/v1/payments/orders/{orderId}` | JWT | Get payment record for an order |

### Delivery (`delivery-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/delivery-agents` | JWT (Admin) | Register a delivery agent |
| `GET` | `/api/v1/delivery-agents` | JWT | List delivery agents |
| `POST` | `/api/v1/deliveries` | JWT | Create a delivery assignment |
| `GET` | `/api/v1/deliveries/{orderId}` | JWT | Get delivery by order ID |
| `PUT` | `/api/v1/deliveries/{assignmentId}/status` | JWT | Update delivery status (`AGENT_ASSIGNED` → `DISPATCHED` → `PICKED_UP` → `DELIVERED`) |

### Notifications (`notification-service`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/v1/notifications/users/{userId}` | JWT | Get notification history for user |

### Platform / Admin

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/v1/platform/architecture` | JWT (Admin) | Architecture info |
| `POST` | `/api/v1/platform/outbox/dispatch` | JWT (Admin) | Manually trigger outbox dispatch |
| `GET` | `/api/actuator/health` | Public | Health check |
| `GET` | `/api/actuator/info` | Public | App info |
| `GET` | `/api/actuator/metrics` | Public | Metrics index |
| `GET` | `/api/actuator/prometheus` | Public | Prometheus scrape endpoint |

---

## Environment Variables

Key environment variables (with defaults for local development). Override by creating a `.env` file in the project root.

| Variable | Default | Description |
|---|---|---|
| `CLOUDKITCHENX_POSTGRES_PASSWORD` | `cloudkitchenx_dev` | PostgreSQL password |
| `CLOUDKITCHENX_JWT_SECRET` | *(insecure dev value)* | JWT signing secret — **change in production** |
| `CLOUDKITCHENX_AWS_REGION` | `us-east-1` | AWS region (LocalStack) |
| `CLOUDKITCHENX_AWS_ACCESS_KEY` | `test` | AWS access key (LocalStack) |
| `CLOUDKITCHENX_AWS_SECRET_KEY` | `test` | AWS secret key (LocalStack) |
| `CLOUDKITCHENX_REDIS_HOST` | `redis` | Redis hostname |
| `CLOUDKITCHENX_REDIS_PORT` | `6379` | Redis port |
| `CLOUDKITCHENX_GRAFANA_ADMIN_USER` | `admin` | Grafana admin username |
| `CLOUDKITCHENX_GRAFANA_ADMIN_PASSWORD` | `admin` | Grafana admin password — **change in production** |
| `CLOUDKITCHENX_NOTIFICATION_EMAIL_FROM` | `no-reply@cloudkitchenx.local` | Notification sender address |
| `CLOUDKITCHENX_NOTIFICATION_INTERNAL_USER_ID` | `00000000-0000-0000-0000-000000000001` | Internal service user ID for notifications |

---

## Testing

### Run all tests

```powershell
.\mvnw.cmd test
```

### Run tests for a single module

```powershell
.\mvnw.cmd -pl notification-service -am test
# Without progress noise:
.\mvnw.cmd --% -ntp -pl order-service -am test
```

Tests use **Testcontainers** to spin up real PostgreSQL and LocalStack instances automatically — no manual infrastructure setup is needed for test execution.

---

## End-to-End Saga Verification

The `verify-extracted-saga.ps1` script exercises both the happy path and the compensation path end-to-end through the API gateway.

### Prerequisites

Make sure the core stack is running first:

```powershell
docker compose up -d `
  postgres redis localstack `
  identity-service user-service restaurant-service `
  order-service payment-service delivery-service api-gateway
```

### Run the verification script

```powershell
powershell -ExecutionPolicy Bypass -File .\infrastructure\scripts\verify-extracted-saga.ps1
```

The script verifies two complete flows:

1. **Happy path** — order reaches `RESTAURANT_CONFIRMED`
   - `PAYMENT_REQUESTED` → `PAYMENT_COMPLETED` → `INVENTORY_RESERVATION_REQUESTED` → `INVENTORY_RESERVED`

2. **Compensation path** — order reaches `CANCELLED`
   - Payment succeeds → inventory reservation fails → `PAYMENT_REFUND_REQUESTED` → `PAYMENT_REFUNDED`

---

## Local Developer URLs Summary

| Service / Tool | URL |
|---|---|
| API Gateway | `http://localhost:8080` |
| identity-service | `http://localhost:8081` |
| user-service | `http://localhost:8082` |
| restaurant-service | `http://localhost:8083` |
| order-service | `http://localhost:8084` |
| payment-service | `http://localhost:8085` |
| delivery-service | `http://localhost:8086` |
| notification-service | `http://localhost:8087` |
| Mailpit inbox (email UI) | `http://localhost:8025` |
| Zipkin tracing | `http://localhost:9411` |
| Prometheus | `http://localhost:9090` |
| Grafana | `http://localhost:3000` |
| LocalStack | `http://localhost:4566` |
| PostgreSQL | `localhost:5432` |
| Redis | `localhost:6379` |
