# CloudKitchenX — Architecture Diagrams

This directory contains Mermaid-based architecture diagrams for the CloudKitchenX platform.  
All diagrams render natively on GitHub, GitLab, and tools like JetBrains IDEs with a Mermaid plugin.

---

## Index

| File | Description |
|---|---|
| [01-system-overview.md](./01-system-overview.md) | High-level system architecture — all services, infrastructure, and external clients |
| [02-service-communication.md](./02-service-communication.md) | Synchronous HTTP communication between services |
| [03-event-messaging-flow.md](./03-event-messaging-flow.md) | Async SNS/SQS event flows between all services |
| [04-order-saga.md](./04-order-saga.md) | Order placement saga — happy path and compensation path sequence diagrams |
| [05-security-auth-flow.md](./05-security-auth-flow.md) | JWT authentication and identity propagation flow |
| [06-data-model.md](./06-data-model.md) | Domain data model and entity relationships per service |
| [07-delivery-lifecycle.md](./07-delivery-lifecycle.md) | Delivery assignment state machine |
| [08-observability-stack.md](./08-observability-stack.md) | Observability pipeline — metrics, tracing, dashboards |
| [09-docker-compose-topology.md](./09-docker-compose-topology.md) | Docker Compose service dependency graph |
| [10-request-lifecycle.md](./10-request-lifecycle.md) | Full lifecycle of an authenticated API request through the gateway |

