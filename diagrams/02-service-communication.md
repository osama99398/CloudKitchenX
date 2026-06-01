# 02 — Service Communication (Synchronous HTTP)

Shows every synchronous REST call between services, including the gateway routing layer and internal service-to-service calls.

```mermaid
graph LR
    subgraph External
        Client["Client\n(Browser / API Consumer)"]
    end

    subgraph Gateway[":8080 api-gateway"]
        GW["Spring Cloud Gateway\n• JwtGatewayFilter\n• RateLimitFilter\n• CorrelationIdGatewayFilter"]
    end

    subgraph Downstream["Downstream Services"]
        IS[":8081\nidentity-service"]
        US[":8082\nuser-service"]
        RS[":8083\nrestaurant-service"]
        OS[":8084\norder-service"]
        PS[":8085\npayment-service"]
        DS[":8086\ndelivery-service"]
        NS[":8087\nnotification-service"]
    end

    Client -->|All requests\n/api/v1/**| GW

    GW -->|"POST /v1/auth/register\nPOST /v1/auth/login\nGET /v1/auth/validate\n(also: JWT validation calls)"| IS
    GW -->|"GET /v1/users/{id}\nPOST /v1/users/{id}/addresses"| US
    GW -->|"POST /v1/restaurants\nGET /v1/restaurants/{id}\nPOST .../menu-items\nPOST .../inventory-items"| RS
    GW -->|"POST /v1/orders\nGET /v1/orders/{id}\nGET .../timeline\nGET .../summary\nPOST .../replay"| OS
    GW -->|"GET /v1/payments/orders/{id}"| PS
    GW -->|"POST /v1/delivery-agents\nGET /v1/delivery-agents\nPOST /v1/deliveries\nGET /v1/deliveries/{id}\nPUT .../status"| DS
    GW -->|"GET /v1/notifications/users/{id}"| NS

    OS -->|"GET /v1/restaurants/{id}\n(validate restaurant + menu\nbefore placing order)"| RS

    NS -->|"GET /v1/users/{id}\n(fetch user contact info\nfor notifications)"| US
    NS -->|"GET /v1/orders/{id}\n(fetch order details\nfor email body)"| OS
```

## Header Propagation

All requests through the gateway carry additional headers injected or forwarded by filters:

| Header | Set by | Used by |
|---|---|---|
| `X-User-Id` | `JwtGatewayFilter` (extracted from JWT) | All downstream services |
| `X-User-Role` | `JwtGatewayFilter` (extracted from JWT) | All downstream services |
| `X-Correlation-Id` | `CorrelationIdGatewayFilter` (generated at gateway) | All downstream services, Zipkin |
| `X-B3-TraceId` | Micrometer Brave (distributed tracing) | Zipkin |

