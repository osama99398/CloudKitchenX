# 01 — System Overview

High-level view of every component in the CloudKitchenX platform — services, infrastructure, developer tools, and external clients.

```mermaid
graph TB
    subgraph Clients["External Clients"]
        Browser["🌐 Browser / Mobile App"]
        CLI["⌨️ CLI / Postman"]
    end

    subgraph Gateway["API Gateway Layer  :8080"]
        GW["api-gateway\n(Spring Cloud Gateway)\nJWT Auth · Rate Limiting · Routing"]
    end

    subgraph Services["Microservices"]
        IS["identity-service\n:8081\nAuth · JWT · User Events"]
        US["user-service\n:8082\nProfiles · Addresses"]
        RS["restaurant-service\n:8083\nMenus · Inventory · Caching"]
        OS["order-service\n:8084\nSaga · Outbox · Event Store"]
        PS["payment-service\n:8085\nPayments · Refunds"]
        DS["delivery-service\n:8086\nAgents · Assignments"]
        NS["notification-service\n:8087\nEmail · SMS · History"]
    end

    subgraph Infrastructure["Infrastructure"]
        PG[("PostgreSQL 16\n:5432")]
        RD[("Redis 7.4\n:6379")]
        LS["LocalStack 3.8\n:4566\nSNS · SQS"]
        MP["Mailpit\n:1025 / :8025\nSMTP Mock"]
    end

    subgraph Observability["Observability"]
        ZK["Zipkin\n:9411\nDistributed Tracing"]
        PR["Prometheus\n:9090\nMetrics Scraping"]
        GF["Grafana\n:3000\nDashboards"]
    end

    subgraph SharedKernel["shared-kernel (library)"]
        SK["Domain Events · ApiResponse\nGlobalExceptionHandler\nCorrelationContext · PlatformRole"]
    end

    Browser -->|HTTPS| GW
    CLI -->|HTTPS| GW

    GW -->|JWT validate| IS
    GW -->|HTTP route| US
    GW -->|HTTP route| RS
    GW -->|HTTP route| OS
    GW -->|HTTP route| PS
    GW -->|HTTP route| DS
    GW -->|HTTP route| NS

    IS --- SK
    US --- SK
    RS --- SK
    OS --- SK
    PS --- SK
    DS --- SK
    NS --- SK

    IS -->|JDBC| PG
    US -->|JDBC| PG
    RS -->|JDBC| PG
    OS -->|JDBC| PG
    PS -->|JDBC| PG
    DS -->|JDBC| PG
    NS -->|JDBC| PG

    RS -->|cache| RD
    GW -->|rate limit| RD

    IS -->|SNS/SQS| LS
    US -->|SNS/SQS| LS
    RS -->|SNS/SQS| LS
    OS -->|SNS/SQS| LS
    PS -->|SNS/SQS| LS
    DS -->|SNS/SQS| LS
    NS -->|SNS/SQS| LS

    NS -->|SMTP| MP

    IS -->|traces| ZK
    US -->|traces| ZK
    RS -->|traces| ZK
    OS -->|traces| ZK
    PS -->|traces| ZK
    DS -->|traces| ZK
    NS -->|traces| ZK
    GW -->|traces| ZK

    PR -->|scrape /actuator/prometheus| IS
    PR -->|scrape /actuator/prometheus| US
    PR -->|scrape /actuator/prometheus| RS
    PR -->|scrape /actuator/prometheus| OS
    PR -->|scrape /actuator/prometheus| PS
    PR -->|scrape /actuator/prometheus| DS
    PR -->|scrape /actuator/prometheus| NS

    GF -->|query| PR
```

