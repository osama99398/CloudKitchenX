# restaurant-service

Phase 13 extracted restaurant and inventory service for CloudKitchenX.

## Responsibilities
- owns the `restaurants` schema (`restaurants`, `restaurant_menu_items`, `inventory_items`)
- serves restaurant, menu, and inventory APIs on port `8083`
- caches restaurant/menu lookups with Redis when enabled
- publishes `MENU_UPDATED`, `INVENTORY_RESERVED`, and `INVENTORY_RESERVATION_FAILED`

## Local run
```powershell
Set-Location "C:\Users\Osama_Siddique\Desktop\CloudKitchenX"
.\mvnw.cmd -pl restaurant-service -am spring-boot:run
```

## Local stack
```powershell
Set-Location "C:\Users\Osama_Siddique\Desktop\CloudKitchenX"
docker compose up --build postgres redis localstack identity-service user-service restaurant-service api-gateway
```

