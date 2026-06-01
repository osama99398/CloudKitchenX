# order-service

Phase 14 bootstrap service for the future extracted order saga.

## Current scope
- runs independently on port `8084`
- exposes a small bootstrap endpoint for smoke verification
- carries shared event contracts needed for async payment and inventory reservation flows
- does **not** yet own order persistence or event-driven saga execution

## Planned responsibilities
- own `placed_orders`, `placed_order_lines`, `order_domain_events`, `order_summary_views`, `outbox_messages`
- publish `PAYMENT_REQUESTED` and `INVENTORY_RESERVATION_REQUESTED`
- consume payment and restaurant result events
- host the event-driven order saga state machine

## Local run
```powershell
Set-Location "C:\Users\Osama_Siddique\Desktop\CloudKitchenX"
.\mvnw.cmd -pl order-service -am spring-boot:run
```

## Smoke check
```powershell
Invoke-RestMethod "http://localhost:8084/internal/bootstrap"
```

