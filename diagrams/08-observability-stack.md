# 08 — Observability Stack

CloudKitchenX ships with a fully pre-wired observability baseline covering **metrics**, **distributed tracing**, and **dashboards**.

---

## Observability Architecture

```mermaid
graph TB
    subgraph Services["Application Services"]
        GW["api-gateway\n:8080"]
        IS["identity-service\n:8081"]
        US["user-service\n:8082"]
        RS["restaurant-service\n:8083"]
        OS["order-service\n:8084"]
        PS["payment-service\n:8085"]
        DS["delivery-service\n:8086"]
        NS["notification-service\n:8087"]
    end

    subgraph Metrics["Metrics Pipeline"]
        ACT["Spring Boot Actuator\n/actuator/prometheus\n(Micrometer registry)"]
        PR["Prometheus\n:9090\nTime-series DB\n(scrape every 15s)"]
        GF["Grafana\n:3000\nDashboards + Alerts"]
    end

    subgraph Tracing["Distributed Tracing"]
        BRAVE["Micrometer Brave\n(in-process tracing)"]
        ZK["Zipkin\n:9411\nTrace storage + UI"]
    end

    GW --> ACT
    IS --> ACT
    US --> ACT
    RS --> ACT
    OS --> ACT
    PS --> ACT
    DS --> ACT
    NS --> ACT

    ACT -->|"HTTP scrape\n/actuator/prometheus"| PR
    PR -->|"PromQL queries"| GF

    GW --> BRAVE
    IS --> BRAVE
    US --> BRAVE
    RS --> BRAVE
    OS --> BRAVE
    PS --> BRAVE
    DS --> BRAVE
    NS --> BRAVE

    BRAVE -->|"POST /api/v2/spans"| ZK
```

---

## Distributed Tracing Flow

Every request is traced end-to-end across service boundaries using **Micrometer Brave** (B3 propagation).

```mermaid
sequenceDiagram
    actor Client
    participant GW as api-gateway
    participant OS as order-service
    participant RS as restaurant-service
    participant ZK as Zipkin :9411

    Client->>GW: POST /api/v1/orders
    Note over GW: TraceId=abc123, SpanId=001 generated

    GW->>OS: POST /v1/orders\nX-B3-TraceId: abc123\nX-B3-SpanId: 002\nX-B3-ParentSpanId: 001
    Note over OS: Continues trace abc123, SpanId=002

    OS->>RS: GET /v1/restaurants/{id}\nX-B3-TraceId: abc123\nX-B3-SpanId: 003\nX-B3-ParentSpanId: 002
    Note over RS: Continues trace abc123, SpanId=003

    RS-->>OS: 200 OK
    OS-->>GW: 201 Created
    GW-->>Client: 201 Created

    GW->>ZK: Report span 001 (api-gateway)
    OS->>ZK: Report span 002 (order-service)
    RS->>ZK: Report span 003 (restaurant-service)

    Note over ZK: Full trace abc123 reconstructed\nlatency per service visible
```

---

## Metrics Reference

### Infrastructure Metrics (auto-collected by Micrometer)

| Metric | Description |
|---|---|
| `http_server_requests_seconds` | HTTP request latency histogram per endpoint |
| `jvm_memory_used_bytes` | JVM heap & non-heap memory usage |
| `jvm_gc_pause_seconds` | Garbage collector pause durations |
| `hikaricp_connections_active` | Active DB connection pool connections |
| `process_cpu_usage` | JVM process CPU utilization |
| `system_cpu_usage` | Host-level CPU utilization |

### Custom Business Metrics (CloudKitchenX-specific)

| Metric | Type | Description |
|---|---|---|
| `cloudkitchenx_orders_placed_total` | Counter | Total orders successfully placed |
| `cloudkitchenx_orders_failed_total` | Counter | Total failed / compensated orders |
| `cloudkitchenx_payments_succeeded_total` | Counter | Total successful payment completions |
| `cloudkitchenx_payments_failed_total` | Counter | Total payment failures |
| `cloudkitchenx_outbox_dispatched_total` | Counter | Total outbox messages dispatched to SNS |
| `cloudkitchenx_saga_duration_seconds` | Histogram | End-to-end synchronous saga duration |

---

## Grafana Dashboard

Grafana is **pre-provisioned** via volume-mounted configuration — no manual setup required.

```mermaid
graph LR
    subgraph Provisioning["Auto-Provisioned on Startup"]
        DS_PROV["Datasource\nobservability/grafana/provisioning/datasources/\nName: CloudKitchenX Prometheus\nURL: http://prometheus:9090"]
        DB_PROV["Dashboard\nobservability/grafana/dashboards/\nName: CloudKitchenX Observability Overview"]
    end

    DS_PROV --> GF["Grafana :3000\nadmin / admin"]
    DB_PROV --> GF
    GF -->|PromQL| PR["Prometheus :9090"]
```

### Access

| URL | Credentials |
|---|---|
| `http://localhost:3000` | `admin` / `admin` |

> ⚠️ Change the Grafana admin password via `CLOUDKITCHENX_GRAFANA_ADMIN_PASSWORD` in production.

---

## Start Observability Stack

```powershell
# Observability only (requires services to already expose /actuator/prometheus)
docker compose up -d prometheus grafana zipkin

# Full stack with observability
docker compose up -d
```

