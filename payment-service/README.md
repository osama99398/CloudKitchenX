# payment-service

Phase 14 extracted payment processor service for CloudKitchenX.

## Responsibilities
- runs independently on port `8085`
- owns the `payments.payment_records` schema/table
- consumes `PAYMENT_REQUESTED` from SQS
- publishes `PAYMENT_COMPLETED`, `PAYMENT_FAILED`, and `PAYMENT_REFUNDED` to SNS
- serves `GET /v1/payments/orders/{orderId}`
- trusts gateway-forwarded `X-User-Id` / `X-User-Role` headers
- preserves idempotency key handling and retry-based payment simulation

## Local run
```powershell
Set-Location "C:\Users\Osama_Siddique\Desktop\CloudKitchenX"
.\mvnw.cmd -pl payment-service -am spring-boot:run
```

## Smoke check
```powershell
Invoke-RestMethod "http://localhost:8085/v1/payments/orders/<order-id>" -Headers @{
  "X-User-Id" = "11111111-1111-1111-1111-111111111111"
  "X-User-Role" = "PLATFORM_ADMIN"
}
```

