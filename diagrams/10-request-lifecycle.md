# 10 — Full Request Lifecycle

Traces the complete journey of an authenticated API request from client to response, showing every layer that participates.

---

## Place Order — Full Request Lifecycle

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client (Browser / App)
    participant DNS as DNS / Load Balancer
    participant GW as api-gateway :8080
    participant Redis as Redis :6379
    participant IS as identity-service :8081
    participant OS as order-service :8084
    participant RS as restaurant-service :8083
    participant PG as PostgreSQL :5432
    participant SNS as LocalStack SNS :4566
    participant ZK as Zipkin :9411

    Client->>DNS: POST /api/v1/orders\nAuthorization: Bearer <JWT>\n{ restaurantId, items, deliveryAddress }

    DNS->>GW: Route to api-gateway :8080

    Note over GW: CorrelationIdGatewayFilter
    GW->>GW: Generate X-Correlation-Id (UUID)
    GW->>GW: Attach to request + response headers

    Note over GW: JwtGatewayFilter
    GW->>IS: GET /v1/auth/validate?token=<JWT>
    IS->>PG: SELECT user credentials WHERE id = sub
    PG-->>IS: User record
    IS->>IS: Verify JWT signature & expiry
    IS-->>GW: 200 OK { userId, role, valid: true }

    Note over GW: RateLimitGatewayFilter
    GW->>Redis: Decrement token bucket\n(key=userId:POST:/api/v1/orders, limit=20/min)
    Redis-->>GW: ✅ Tokens available

    Note over GW: Request forwarding
    GW->>GW: Inject X-User-Id: {userId}
    GW->>GW: Inject X-User-Role: {role}
    GW->>OS: POST /v1/orders\n+ X-User-Id, X-User-Role, X-Correlation-Id, X-B3-TraceId

    Note over OS: ForwardedIdentityFilter
    OS->>OS: Extract X-User-Id + X-User-Role
    OS->>OS: Populate SecurityContext

    Note over OS: OrderApplicationService
    OS->>RS: GET /v1/restaurants/{restaurantId}\n(validate restaurant & menu items)
    RS->>PG: SELECT restaurant + menu_items
    PG-->>RS: Restaurant + menu data
    RS-->>OS: 200 OK { restaurant, menuItems }

    OS->>OS: Build order domain object
    OS->>OS: Calculate total amount
    OS->>OS: Check idempotency key

    Note over OS: DB Transaction (atomic)
    OS->>PG: INSERT placed_orders
    OS->>PG: INSERT placed_order_lines
    OS->>PG: INSERT order_domain_events (ORDER_PLACED)
    OS->>PG: INSERT outbox_messages (PAYMENT_REQUESTED)
    PG-->>OS: Commit ✅

    Note over OS: Outbox Dispatcher
    OS->>SNS: Publish PAYMENT_REQUESTED\nto payment-requests topic
    OS->>PG: UPDATE outbox_messages SET dispatched=true

    OS->>ZK: Report order-service span
    OS-->>GW: 201 Created { orderId, status: PENDING, ... }

    GW->>ZK: Report api-gateway span
    GW-->>Client: 201 Created\n{ orderId, status: PENDING }\nX-Correlation-Id: {uuid}
```

---

## Request Filter Chain (api-gateway)

```mermaid
flowchart TD
    REQ["Inbound Request"] --> F1

    F1["1. CorrelationIdGatewayFilter\n• Generate UUID\n• Set X-Correlation-Id header"]
    F1 --> F2

    F2["2. JwtGatewayFilter\n• Extract Bearer token\n• Call identity-service /validate\n• Reject 401 if invalid\n• Inject X-User-Id, X-User-Role"]
    F2 --> F3

    F3["3. RateLimitGatewayFilter\n• Select key (IP or userId)\n• Check Redis token bucket\n• Reject 429 if exhausted"]
    F3 --> F4

    F4["4. Spring Cloud Gateway Router\n• Match route by path prefix\n• Forward to downstream service"]
    F4 --> SVC["Downstream Service"]

    SVC --> RESP["Response"]
    RESP --> F5

    F5["5. Response Filter\n• Forward X-Correlation-Id\n• Forward rate-limit headers"]
    F5 --> CLIENT["Client"]
```

---

## Error Response Scenarios

```mermaid
flowchart TD
    REQ["Inbound Request"] --> JWT_CHECK{"JWT valid?"}

    JWT_CHECK -->|No token| R401A["401 Unauthorized\n{ code: MISSING_TOKEN }"]
    JWT_CHECK -->|Expired| R401B["401 Unauthorized\n{ code: TOKEN_EXPIRED }"]
    JWT_CHECK -->|Invalid signature| R401C["401 Unauthorized\n{ code: INVALID_TOKEN }"]
    JWT_CHECK -->|Valid| RL_CHECK{"Rate limit OK?"}

    RL_CHECK -->|Exhausted| R429["429 Too Many Requests\nRetry-After: N\nX-RateLimit-*\n{ code: RATE_LIMIT_EXCEEDED }"]
    RL_CHECK -->|OK| DS_CALL["Forward to downstream service"]

    DS_CALL --> DS_CHECK{"Downstream response?"}
    DS_CHECK -->|404 Not Found| R404["404 Not Found\n{ code: RESOURCE_NOT_FOUND }"]
    DS_CHECK -->|400 Bad Request| R400["400 Bad Request\n{ code: VALIDATION_ERROR, errors: [...] }"]
    DS_CHECK -->|403 Forbidden| R403["403 Forbidden\n{ code: ACCESS_DENIED }"]
    DS_CHECK -->|500 Internal Error| R500["500 Internal Server Error\n{ code: INTERNAL_ERROR }"]
    DS_CHECK -->|2xx| R2XX["2xx Success\nForward response to client"]
```

