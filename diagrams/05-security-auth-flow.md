# 05 — Security & Auth Flow

CloudKitchenX uses **JWT-based authentication** issued by the `identity-service`.  
The `api-gateway` is the sole JWT validation point. All downstream services trust forwarded identity headers.

---

## Registration Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant GW as api-gateway
    participant IS as identity-service
    participant SNS as LocalStack SNS
    participant US as user-service

    User->>GW: POST /api/v1/auth/register\n{ email, password, name }
    GW->>GW: Rate limit check (5 req/min/IP via Redis)
    GW->>IS: POST /v1/auth/register (forwarded)
    IS->>IS: Hash password (BCrypt)
    IS->>IS: Persist user credentials
    IS->>SNS: Publish USER_REGISTERED event
    IS-->>GW: 201 Created { userId, email }
    GW-->>User: 201 Created

    SNS->>US: Deliver USER_REGISTERED (user-registered-events-queue)
    US->>US: Create user profile record
```

---

## Login & JWT Issuance Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant GW as api-gateway
    participant IS as identity-service

    User->>GW: POST /api/v1/auth/login\n{ email, password }
    GW->>GW: Rate limit check (10 req/min/IP via Redis)
    GW->>IS: POST /v1/auth/login (forwarded)
    IS->>IS: Load user credentials
    IS->>IS: Verify BCrypt hash
    IS->>IS: Issue JWT\n(sub=userId, role, exp=24h)
    IS-->>GW: 200 OK { accessToken, expiresIn }
    GW-->>User: 200 OK { accessToken, expiresIn }
```

---

## Authenticated Request Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant GW as api-gateway
    participant IS as identity-service
    participant SVC as Any Downstream Service
    participant Redis as Redis

    User->>GW: GET /api/v1/orders/{id}\nAuthorization: Bearer <JWT>

    GW->>GW: Extract JWT from Authorization header
    GW->>IS: GET /v1/auth/validate?token=<JWT>
    IS->>IS: Verify JWT signature & expiry
    IS-->>GW: 200 OK { userId, role, valid: true }

    GW->>Redis: Check rate limit bucket\n(key = userId, limit = 100 req/min)
    Redis-->>GW: Bucket OK (tokens remaining)

    GW->>GW: Inject X-User-Id: {userId}
    GW->>GW: Inject X-User-Role: {role}
    GW->>GW: Inject X-Correlation-Id: {uuid}

    GW->>SVC: GET /v1/orders/{id}\n+ X-User-Id, X-User-Role, X-Correlation-Id

    SVC->>SVC: ForwardedIdentityFilter reads\nX-User-Id + X-User-Role headers
    SVC->>SVC: Populate SecurityContext
    SVC->>SVC: Process request (authorize by role if needed)
    SVC-->>GW: 200 OK { order data }
    GW-->>User: 200 OK { order data }
```

---

## Rate Limit Exceeded Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant GW as api-gateway
    participant Redis as Redis (Redisson)

    User->>GW: POST /api/v1/orders (6th request within 1 min)
    GW->>Redis: Decrement token bucket\n(key = userId, limit = 20 req/min)
    Redis-->>GW: ❌ Bucket exhausted (0 tokens)
    GW-->>User: 429 Too Many Requests\nRetry-After: 60\nX-RateLimit-Limit: 20\nX-RateLimit-Remaining: 0\nX-RateLimit-Reset: <epoch>\n{ code: "RATE_LIMIT_EXCEEDED" }
```

---

## Identity & Role Model

```mermaid
graph TD
    subgraph Roles["Platform Roles (PlatformRole enum)"]
        ADMIN["PLATFORM_ADMIN\n• Full access\n• Can create restaurants\n• Can register delivery agents\n• Can trigger outbox dispatch"]
        USER["CUSTOMER\n• Place orders\n• View own orders & payments\n• Manage own addresses"]
        RESTAURANT["RESTAURANT_OWNER\n• Manage restaurant menus\n• Adjust inventory"]
        AGENT["DELIVERY_AGENT\n• Update delivery status"]
    end

    subgraph HeaderPropagation["Propagated Identity Headers"]
        XUI["X-User-Id: UUID"]
        XUR["X-User-Role: PLATFORM_ADMIN | CUSTOMER | ..."]
        XCI["X-Correlation-Id: UUID (per request)"]
    end

    ADMIN --> XUI
    USER --> XUI
    RESTAURANT --> XUI
    AGENT --> XUI
    XUI --> XUR
    XUI --> XCI
```

