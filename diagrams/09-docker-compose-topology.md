# 09 — Docker Compose Topology

Service dependency graph and startup ordering for the `docker-compose.yml` configuration.

---

## Dependency Graph

```mermaid
graph TD
    subgraph Infrastructure["Infrastructure (no dependencies)"]
        PG["postgres\n:5432\nHealthcheck: pg_isready"]
        RD["redis\n:6379\nHealthcheck: redis-cli ping"]
        LS["localstack\n:4566\nHealthcheck: awslocal sqs list-queues"]
        MP["mailpit\n:1025 / :8025\nHealthcheck: wget localhost:8025"]
        ZK["zipkin\n:9411"]
    end

    subgraph Observability["Observability"]
        PR["prometheus\n:9090\ndepends_on: postgres✅ redis✅"]
        GF["grafana\n:3000\ndepends_on: prometheus"]
    end

    subgraph AppServices["Application Services"]
        IS["identity-service\n:8081\ndepends_on: postgres✅ localstack✅"]
        US["user-service\n:8082\ndepends_on: postgres✅ localstack✅"]
        RS["restaurant-service\n:8083\ndepends_on: postgres✅ redis✅ localstack✅"]
        OS["order-service\n:8084\ndepends_on: postgres✅ localstack✅"]
        PS["payment-service\n:8085\ndepends_on: postgres✅ localstack✅"]
        DS["delivery-service\n:8086\ndepends_on: postgres✅ localstack✅"]
        NS["notification-service\n:8087\ndepends_on: postgres✅ localstack✅ mailpit✅"]
        GW["api-gateway\n:8080\ndepends_on: redis✅"]
    end

    PG -->|healthy| IS
    PG -->|healthy| US
    PG -->|healthy| RS
    PG -->|healthy| OS
    PG -->|healthy| PS
    PG -->|healthy| DS
    PG -->|healthy| NS
    PG -->|healthy| PR

    RD -->|healthy| RS
    RD -->|healthy| GW
    RD -->|healthy| PR

    LS -->|healthy| IS
    LS -->|healthy| US
    LS -->|healthy| RS
    LS -->|healthy| OS
    LS -->|healthy| PS
    LS -->|healthy| DS
    LS -->|healthy| NS

    MP -->|healthy| NS

    PR --> GF
```

---

## Startup Order (Recommended)

```mermaid
flowchart LR
    subgraph Phase1["Phase 1 — Infrastructure"]
        P1A["postgres"] 
        P1B["redis"]
        P1C["localstack"]
        P1D["mailpit"]
        P1E["zipkin"]
    end

    subgraph Phase2["Phase 2 — Application Services"]
        P2A["identity-service"]
        P2B["user-service"]
        P2C["restaurant-service"]
        P2D["order-service"]
        P2E["payment-service"]
        P2F["delivery-service"]
        P2G["notification-service"]
    end

    subgraph Phase3["Phase 3 — Gateway"]
        P3A["api-gateway"]
    end

    subgraph Phase4["Phase 4 — Observability (optional)"]
        P4A["prometheus"]
        P4B["grafana"]
    end

    Phase1 --> Phase2
    Phase2 --> Phase3
    Phase3 --> Phase4
```

---

## Port Map

| Container | Host Port | Container Port | Protocol |
|---|---|---|---|
| `cloudkitchenx-postgres` | `5432` | `5432` | TCP (PostgreSQL) |
| `cloudkitchenx-redis` | `6379` | `6379` | TCP (Redis) |
| `cloudkitchenx-localstack` | `4566` | `4566` | HTTP (AWS API) |
| `cloudkitchenx-mailpit` | `1025` | `1025` | TCP (SMTP) |
| `cloudkitchenx-mailpit` | `8025` | `8025` | HTTP (Web UI) |
| `cloudkitchenx-zipkin` | `9411` | `9411` | HTTP |
| `cloudkitchenx-prometheus` | `9090` | `9090` | HTTP |
| `cloudkitchenx-grafana` | `3000` | `3000` | HTTP |
| `cloudkitchenx-identity-service` | `8081` | `8081` | HTTP |
| `cloudkitchenx-user-service` | `8082` | `8082` | HTTP |
| `cloudkitchenx-restaurant-service` | `8083` | `8083` | HTTP |
| `cloudkitchenx-order-service` | `8084` | `8084` | HTTP |
| `cloudkitchenx-payment-service` | `8085` | `8085` | HTTP |
| `cloudkitchenx-delivery-service` | `8086` | `8086` | HTTP |
| `cloudkitchenx-notification-service` | `8087` | `8087` | HTTP |
| `cloudkitchenx-api-gateway` | `8080` | `8080` | HTTP |

---

## Named Volumes

| Volume | Used by | Purpose |
|---|---|---|
| `postgres_data` | postgres | Persistent database storage |
| `redis_data` | redis | Persistent Redis AOF data |
| `localstack_data` | localstack | Persistent SNS/SQS state |
| `prometheus_data` | prometheus | Time-series metrics storage |
| `grafana_data` | grafana | Dashboard & datasource state |

---

## Quick Commands

```powershell
# Start everything
docker compose up -d

# Start core stack only (no observability)
docker compose up -d postgres redis localstack mailpit zipkin `
  identity-service user-service restaurant-service `
  order-service payment-service delivery-service notification-service api-gateway

# View logs for a specific service
docker compose logs -f order-service

# Check all container health statuses
docker compose ps

# Stop everything
docker compose down

# Stop and remove volumes
docker compose down -v
```

