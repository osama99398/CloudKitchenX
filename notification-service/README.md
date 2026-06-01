# Notification Service

Phase 16 notification service for CloudKitchenX.

## Responsibilities
- consumes domain events from `notification-queue`
- renders seeded email and SMS templates
- delivers email over SMTP to Mailpit in local/dev
- stores notification history with idempotent per-event/per-channel persistence
- exposes `GET /api/v1/notifications/users/{userId}` through the gateway

## Local email testing
- SMTP target: `localhost:1025`
- Mailpit inbox UI: `http://localhost:8025`
- Default sender: `no-reply@cloudkitchenx.local`

## Local run
```powershell
mvn -pl notification-service -am spring-boot:run
```

## Tests
```powershell
.\mvnw.cmd --% -ntp -pl notification-service -am test
```

