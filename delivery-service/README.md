# delivery-service

Delivery lifecycle service for CloudKitchenX.

## Responsibilities

- register and list delivery agents
- create delivery assignments for confirmed orders
- assign the next available agent using a simple round-robin-friendly strategy
- progress assignments through `AGENT_ASSIGNED -> DISPATCHED -> PICKED_UP -> DELIVERED`
- release agents back to `AVAILABLE` when a delivery completes or fails

## Local run

```powershell
mvnw.cmd -pl shared-kernel,delivery-service -am spring-boot:run -Dspring-boot.run.profiles=local
```

## HTTP endpoints

- `POST /v1/delivery-agents`
- `GET /v1/delivery-agents`
- `POST /v1/deliveries`
- `GET /v1/deliveries/{orderId}`
- `PUT /v1/deliveries/{assignmentId}/status`

