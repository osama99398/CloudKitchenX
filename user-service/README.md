# user-service

Phase 12 extracted user profile service for CloudKitchenX.

## Responsibilities
- owns the `users` schema (`user_profiles`, `user_addresses`)
- consumes `USER_REGISTERED` from SQS and auto-provisions profiles
- serves `/v1/users/{userId}` and address management endpoints
- trusts gateway-forwarded `X-User-Id` / `X-User-Role` headers

## Local run
```powershell
Set-Location "C:\Users\Osama_Siddique\Desktop\CloudKitchenX"
.\mvnw.cmd -pl user-service -am spring-boot:run
```

## Local stack
```powershell
Set-Location "C:\Users\Osama_Siddique\Desktop\CloudKitchenX"
docker compose up --build postgres localstack redis identity-service user-service api-gateway
```

