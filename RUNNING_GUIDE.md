# CloudKitchenX — Complete Running Guide

Step-by-step instructions for setting up, running, placing a full end-to-end order, and inspecting every part of the platform.

---

## Table of Contents

1. [Prerequisites](#1-prerequisites)
2. [Clone & Build](#2-clone--build)
3. [Start the Stack](#3-start-the-stack)
4. [Verify All Services Are Healthy](#4-verify-all-services-are-healthy)
5. [End-to-End Order Placement (Manual Walkthrough)](#5-end-to-end-order-placement-manual-walkthrough)
   - [Step 5.1 — Register a Restaurant Owner](#step-51--register-a-restaurant-owner)
   - [Step 5.2 — Register a Customer](#step-52--register-a-customer)
   - [Step 5.3 — Create a Restaurant](#step-53--create-a-restaurant)
   - [Step 5.4 — Add a Menu Item](#step-54--add-a-menu-item)
   - [Step 5.5 — Add Inventory](#step-55--add-inventory)
   - [Step 5.6 — Register a Delivery Agent](#step-56--register-a-delivery-agent)
   - [Step 5.7 — Place an Order (Happy Path)](#step-57--place-an-order-happy-path)
   - [Step 5.8 — Poll Order Status](#step-58--poll-order-status)
   - [Step 5.9 — Check Payment Record](#step-59--check-payment-record)
   - [Step 5.10 — Check Delivery Assignment](#step-510--check-delivery-assignment)
   - [Step 5.11 — Advance Delivery to Delivered](#step-511--advance-delivery-to-delivered)
   - [Step 5.12 — View Full Order Timeline](#step-512--view-full-order-timeline)
   - [Step 5.13 — Place a Compensated Order (Sad Path)](#step-513--place-a-compensated-order-sad-path)
6. [Automated End-to-End Verification](#6-automated-end-to-end-verification)
7. [View the Database](#7-view-the-database)
8. [View Emails (Mailpit)](#8-view-emails-mailpit)
9. [View Distributed Traces (Zipkin)](#9-view-distributed-traces-zipkin)
10. [View Metrics & Dashboards (Prometheus + Grafana)](#10-view-metrics--dashboards-prometheus--grafana)
11. [Inspect SNS/SQS Queues (LocalStack)](#11-inspect-snssqs-queues-localstack)
12. [View Service Logs](#12-view-service-logs)
13. [Useful Actuator Endpoints](#13-useful-actuator-endpoints)
14. [Stop the Stack](#14-stop-the-stack)
15. [Troubleshooting](#15-troubleshooting)

---

## 1. Prerequisites

Install the following before continuing:

| Tool | Version | Download |
|---|---|---|
| **Java JDK** | 17+ | https://adoptium.net |
| **Docker Desktop** | 4.x+ | https://www.docker.com/products/docker-desktop |
| **Docker Compose** | v2 (included with Docker Desktop) | — |
| **PowerShell** | 5.1+ (included with Windows) | — |

> **Verify your setup:**
> ```powershell
> java -version          # should print: openjdk 17...
> docker --version       # should print: Docker version 25+
> docker compose version # should print: Docker Compose version v2+
> ```

---

## 2. Clone & Build

```powershell
# Navigate to your workspace
cd C:\Users\Osama_Siddique\Desktop\CloudKitchenX

# Build all modules (skip tests for faster first build)
.\mvnw.cmd clean package -DskipTests
```

> ✅ Expected output: `BUILD SUCCESS` at the end.  
> This compiles all 9 Maven modules and produces Docker-ready JARs in each service's `target/` folder.

---

## 3. Start the Stack

Start all services with a single command:

```powershell
docker compose up -d
```

This starts (in dependency order):
1. `postgres` — PostgreSQL 16 database
2. `redis` — Redis 7.4 cache & rate-limit store
3. `localstack` — LocalStack (emulates AWS SNS + SQS), auto-creates all topics & queues via `01-bootstrap-messaging.sh`
4. `mailpit` — SMTP mock for email capture
5. `zipkin` — Distributed tracing backend
6. `identity-service`, `user-service`, `restaurant-service`, `order-service`, `payment-service`, `delivery-service`, `notification-service`
7. `api-gateway` — Routes all traffic, validates JWTs, enforces rate limits
8. `prometheus`, `grafana` — Metrics + dashboards

> ⏱️ **First start takes 2–3 minutes** (Docker image pulls + Spring Boot startup + Flyway migrations).

---

## 4. Verify All Services Are Healthy

Check that all services are up and responding:

```powershell
# Check all container statuses
docker compose ps
```

All containers should show `healthy` or `running`.

Then ping the health endpoints:

```powershell
# Gateway health (most important — confirms all routing is live)
Invoke-RestMethod "http://localhost:8080/api/actuator/health"

# Individual service health checks
Invoke-RestMethod "http://localhost:8081/actuator/health"   # identity-service
Invoke-RestMethod "http://localhost:8082/actuator/health"   # user-service
Invoke-RestMethod "http://localhost:8083/actuator/health"   # restaurant-service
Invoke-RestMethod "http://localhost:8084/actuator/health"   # order-service
Invoke-RestMethod "http://localhost:8085/actuator/health"   # payment-service
Invoke-RestMethod "http://localhost:8086/actuator/health"   # delivery-service
Invoke-RestMethod "http://localhost:8087/actuator/health"   # notification-service
```

> ✅ Each should return `{ "status": "UP" }`.

---

## 5. End-to-End Order Placement (Manual Walkthrough)

All calls go through the **API Gateway at `http://localhost:8080`**.  
Copy the tokens and IDs from each step — you'll need them in later steps.

---

### Step 5.1 — Register a Restaurant Owner

```powershell
$ownerReg = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/auth/register" `
  -ContentType "application/json" `
  -Body '{
    "email": "owner@cloudkitchenx.dev",
    "password": "Password123!",
    "fullName": "Restaurant Owner",
    "role": "RESTAURANT_ADMIN"
  }'

$ownerToken  = $ownerReg.data.accessToken
$ownerUserId = $ownerReg.data.userId

Write-Host "Owner Token : $ownerToken"
Write-Host "Owner UserId: $ownerUserId"
```

---

### Step 5.2 — Register a Customer

```powershell
$customerReg = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/auth/register" `
  -ContentType "application/json" `
  -Body '{
    "email": "customer@cloudkitchenx.dev",
    "password": "Password123!",
    "fullName": "Jane Customer",
    "role": "CUSTOMER"
  }'

$customerToken  = $customerReg.data.accessToken
$customerUserId = $customerReg.data.userId

Write-Host "Customer Token : $customerToken"
Write-Host "Customer UserId: $customerUserId"
```

> 📬 **Behind the scenes:** `identity-service` publishes a `USER_REGISTERED` SNS event. `user-service` consumes it from SQS and creates a user profile automatically.

---

### Step 5.3 — Create a Restaurant

```powershell
$restaurantResp = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/restaurants" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body "{
    `"ownerUserId`": `"$ownerUserId`",
    `"name`": `"The Cloud Kitchen`",
    `"cuisine`": `"Mediterranean`"
  }"

$restaurantId = $restaurantResp.data.restaurantId
Write-Host "Restaurant ID: $restaurantId"
```

---

### Step 5.4 — Add a Menu Item

```powershell
$menuResp = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/restaurants/$restaurantId/menu-items" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body '{
    "name": "Grilled Chicken Bowl",
    "description": "Tender grilled chicken with rice and salad",
    "price": 14.99,
    "available": true
  }'

$menuItemId = $menuResp.data.menuItems[0].menuItemId
Write-Host "Menu Item ID: $menuItemId"
```

---

### Step 5.5 — Add Inventory

```powershell
$invResp = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/restaurants/$restaurantId/inventory-items" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body "{
    `"menuItemId`": `"$menuItemId`",
    `"itemName`": `"Grilled Chicken Bowl`",
    `"availableQuantity`": 20,
    `"reorderThreshold`": 3
  }"

$inventoryItemId = $invResp.data.inventoryItemId
Write-Host "Inventory Item ID: $inventoryItemId"
```

---

### Step 5.6 — Register a Delivery Agent

```powershell
$agentResp = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/delivery-agents" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body '{
    "name": "Alex Rider",
    "phone": "+44 7700 900000"
  }'

$agentId = $agentResp.data.agentId
Write-Host "Delivery Agent ID: $agentId"
```

---

### Step 5.7 — Place an Order (Happy Path)

```powershell
$idempotencyKey = [guid]::NewGuid().ToString()

$orderResp = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/orders" `
  -ContentType "application/json" `
  -Headers @{
    Authorization    = "Bearer $customerToken"
    "Idempotency-Key" = $idempotencyKey
  } `
  -Body "{
    `"customerUserId`": `"$customerUserId`",
    `"restaurantId`": `"$restaurantId`",
    `"paymentSimulationMode`": `"SUCCESS`",
    `"orderLines`": [
      {
        `"menuItemId`": `"$menuItemId`",
        `"quantity`": 2
      }
    ]
  }"

$orderId = $orderResp.data.orderId
Write-Host "Order ID    : $orderId"
Write-Host "Order Status: $($orderResp.data.status)"
```

> 📌 **`paymentSimulationMode`** controls the payment outcome:
> - `"SUCCESS"` → payment completes, inventory is reserved, order reaches `RESTAURANT_CONFIRMED`
> - `"FAILURE"` → payment fails, order is immediately `CANCELLED`

> 🔁 **What happens asynchronously after this call returns:**
> 1. `order-service` publishes `PAYMENT_REQUESTED` to SNS
> 2. `payment-service` processes payment → publishes `PAYMENT_COMPLETED`
> 3. `order-service` publishes `INVENTORY_RESERVATION_REQUESTED`
> 4. `restaurant-service` reserves stock → publishes `INVENTORY_RESERVED`
> 5. `order-service` transitions to `RESTAURANT_CONFIRMED`
> 6. `order-service` publishes `ORDER_CONFIRMED`
> 7. `delivery-service` assigns an agent → publishes `DELIVERY_ASSIGNED`
> 8. `notification-service` sends a confirmation email

---

### Step 5.8 — Poll Order Status

The saga runs asynchronously. Poll until the order reaches a terminal state:

```powershell
# Poll every 2 seconds until RESTAURANT_CONFIRMED or CANCELLED
$authHeader = @{ Authorization = "Bearer $customerToken" }

do {
    Start-Sleep -Seconds 2
    $orderStatus = Invoke-RestMethod `
      -Uri "http://localhost:8080/api/v1/orders/$orderId" `
      -Headers $authHeader
    Write-Host "Current status: $($orderStatus.data.status)"
} while ($orderStatus.data.status -notin @('RESTAURANT_CONFIRMED','DELIVERY_ASSIGNED','DELIVERED','CANCELLED'))

Write-Host "Final status: $($orderStatus.data.status)"
$orderStatus.data | ConvertTo-Json -Depth 5
```

> ✅ Expected final status for a `SUCCESS` payment: **`RESTAURANT_CONFIRMED`** → then **`DELIVERY_ASSIGNED`** after the delivery agent is assigned.

---

### Step 5.9 — Check Payment Record

```powershell
$payment = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/payments/orders/$orderId" `
  -Headers @{ Authorization = "Bearer $customerToken" }

$payment.data | ConvertTo-Json -Depth 5
```

> ✅ Expected `status`: **`AUTHORIZED`** for a successful payment.

---

### Step 5.10 — Check Delivery Assignment

```powershell
$delivery = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/deliveries/$orderId" `
  -Headers @{ Authorization = "Bearer $customerToken" }

$assignmentId = $delivery.data.assignmentId
Write-Host "Assignment ID    : $assignmentId"
Write-Host "Assignment Status: $($delivery.data.status)"
Write-Host "Agent ID         : $($delivery.data.agentId)"
```

---

### Step 5.11 — Advance Delivery to Delivered

Progress the delivery through its lifecycle using the assignment ID:

```powershell
# Step 1: Dispatch
Invoke-RestMethod -Method PUT `
  -Uri "http://localhost:8080/api/v1/deliveries/$assignmentId/status" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body '{ "status": "DISPATCHED" }'

# Step 2: Picked Up
Invoke-RestMethod -Method PUT `
  -Uri "http://localhost:8080/api/v1/deliveries/$assignmentId/status" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body '{ "status": "PICKED_UP" }'

# Step 3: Delivered
Invoke-RestMethod -Method PUT `
  -Uri "http://localhost:8080/api/v1/deliveries/$assignmentId/status" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body '{ "status": "DELIVERED" }'

Write-Host "Delivery complete!"
```

> 📬 `notification-service` sends a "Your order has been delivered!" email at this point.

---

### Step 5.12 — View Full Order Timeline

The order event store records every state transition. View the complete timeline:

```powershell
$timeline = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/orders/$orderId/timeline" `
  -Headers @{ Authorization = "Bearer $customerToken" }

$timeline.data | ForEach-Object {
    Write-Host "$($_.occurredAt)  $($_.eventType)"
}
```

> ✅ Expected events for a fully delivered order:
> ```
> ORDER_PLACED
> PAYMENT_REQUESTED
> PAYMENT_COMPLETED
> INVENTORY_RESERVATION_REQUESTED
> INVENTORY_RESERVED
> RESTAURANT_CONFIRMED
> ORDER_CONFIRMED
> DELIVERY_ASSIGNED
> DELIVERY_COMPLETED
> ```

You can also replay the order summary projection from the event store:

```powershell
Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/orders/$orderId/summary/replay" `
  -Headers @{ Authorization = "Bearer $customerToken" }
```

---

### Step 5.13 — Place a Compensated Order (Sad Path)

First, drain all inventory to force a reservation failure:

```powershell
# Set inventory to 0 to force INVENTORY_RESERVATION_FAILED
Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/restaurants/$restaurantId/inventory-items/$inventoryItemId/adjustments" `
  -ContentType "application/json" `
  -Headers @{ Authorization = "Bearer $ownerToken" } `
  -Body '{ "quantityDelta": -20 }'

Write-Host "Inventory drained to 0"
```

Now place a new order — payment will succeed but inventory will fail, triggering compensation:

```powershell
$compKey = [guid]::NewGuid().ToString()

$compOrder = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/orders" `
  -ContentType "application/json" `
  -Headers @{
    Authorization    = "Bearer $customerToken"
    "Idempotency-Key" = $compKey
  } `
  -Body "{
    `"customerUserId`": `"$customerUserId`",
    `"restaurantId`": `"$restaurantId`",
    `"paymentSimulationMode`": `"SUCCESS`",
    `"orderLines`": [{ `"menuItemId`": `"$menuItemId`", `"quantity`": 1 }]
  }"

$compOrderId = $compOrder.data.orderId
Write-Host "Compensation Order ID: $compOrderId"

# Poll until CANCELLED
do {
    Start-Sleep -Seconds 2
    $compStatus = Invoke-RestMethod `
      -Uri "http://localhost:8080/api/v1/orders/$compOrderId" `
      -Headers @{ Authorization = "Bearer $customerToken" }
    Write-Host "Status: $($compStatus.data.status)"
} while ($compStatus.data.status -ne 'CANCELLED')

Write-Host "Order cancelled and payment refunded!"

# Verify the payment was refunded
$compPayment = Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/payments/orders/$compOrderId" `
  -Headers @{ Authorization = "Bearer $customerToken" }

Write-Host "Payment status: $($compPayment.data.status)"  # Should be REFUNDED
```

> ✅ Expected compensation timeline:
> ```
> ORDER_PLACED → PAYMENT_REQUESTED → PAYMENT_COMPLETED →
> INVENTORY_RESERVATION_REQUESTED → INVENTORY_RESERVATION_FAILED →
> PAYMENT_REFUND_REQUESTED → PAYMENT_REFUNDED → ORDER_CANCELLED
> ```

---

## 6. Automated End-to-End Verification

Run the full saga verification script (builds + starts + tests both paths automatically):

```powershell
powershell -ExecutionPolicy Bypass -File .\infrastructure\scripts\verify-extracted-saga.ps1
```

> ✅ Expected output ends with a JSON summary showing:
> ```json
> {
>   "successOrderStatus": "RESTAURANT_CONFIRMED",
>   "successPaymentStatus": "AUTHORIZED",
>   "compensatedOrderStatus": "CANCELLED",
>   "compensatedPaymentStatus": "REFUNDED",
>   "compensatedTimeline": "ORDER_PLACED,...,INVENTORY_RESERVATION_FAILED,...,PAYMENT_REFUNDED,ORDER_CANCELLED"
> }
> ```

---

## 7. View the Database

### Option A — pgAdmin (GUI, recommended)

1. Download and install **pgAdmin 4**: https://www.pgadmin.org/download/
2. Open pgAdmin → right-click **Servers** → **Register → Server**
3. Fill in:
   - **Name:** `CloudKitchenX Local`
   - **Host:** `localhost`
   - **Port:** `5432`
   - **Database:** `cloudkitchenx`
   - **Username:** `cloudkitchenx`
   - **Password:** `cloudkitchenx_dev`
4. Click **Save** → expand the server → navigate to **Databases → cloudkitchenx → Schemas → public → Tables**

### Option B — DBeaver (GUI, free universal DB tool)

1. Download: https://dbeaver.io/download/
2. New Connection → PostgreSQL
3. Use same credentials as above

### Option C — psql (CLI)

```powershell
# Connect via Docker (no local psql install needed)
docker exec -it cloudkitchenx-postgres psql -U cloudkitchenx -d cloudkitchenx
```

### Key Tables to Explore

| Table | Service | What's in it |
|---|---|---|
| `identity_users` | identity-service | User credentials, roles |
| `user_profiles` | user-service | User full names, emails |
| `user_addresses` | user-service | Delivery addresses |
| `restaurants` | restaurant-service | Restaurant records |
| `menu_items` | restaurant-service | Menu items per restaurant |
| `inventory_items` | restaurant-service | Stock levels |
| `inventory_adjustments` | restaurant-service | Stock change history |
| `placed_orders` | order-service | Orders and their status |
| `placed_order_lines` | order-service | Line items per order |
| `order_domain_events` | order-service | Full event history (event store) |
| `order_summary_views` | order-service | Projected order summaries |
| `outbox_messages` | order-service | Outbox dispatch log |
| `payment_records` | payment-service | Payment records |
| `payment_refund_records` | payment-service | Refund records |
| `delivery_agents` | delivery-service | Registered agents |
| `delivery_assignments` | delivery-service | Delivery assignments |
| `notification_records` | notification-service | Sent notification history |

### Useful SQL Queries

```sql
-- See all orders and their current status
SELECT id, status, total_amount, placed_at FROM placed_orders ORDER BY placed_at DESC;

-- See the full event timeline for a specific order
SELECT event_type, occurred_at, payload
FROM order_domain_events
WHERE order_id = '<your-order-id>'
ORDER BY occurred_at;

-- See all payment records
SELECT order_id, status, amount, created_at FROM payment_records ORDER BY created_at DESC;

-- See pending outbox messages
SELECT id, event_type, dispatched, created_at FROM outbox_messages WHERE dispatched = false;

-- See delivery assignments
SELECT da.id, da.status, da.assigned_at, ag.name as agent_name
FROM delivery_assignments da
JOIN delivery_agents ag ON da.agent_id = ag.id
ORDER BY da.assigned_at DESC;

-- See sent notifications
SELECT user_id, channel, template_key, status, sent_at
FROM notification_records
ORDER BY sent_at DESC;
```

---

## 8. View Emails (Mailpit)

All outbound emails from `notification-service` are captured by **Mailpit** in local development — no real emails are sent.

**Open Mailpit inbox:**
```
http://localhost:8025
```

You will see emails for:
- **User registration** confirmation
- **Order placed** confirmation
- **Order confirmed** (restaurant accepted)
- **Delivery assigned** (agent on the way)
- **Delivery completed** (order delivered)
- **Order cancelled** + refund notification (compensation path)

> 📬 The sender address is `no-reply@cloudkitchenx.local` (configurable via `CLOUDKITCHENX_NOTIFICATION_EMAIL_FROM`).

---

## 9. View Distributed Traces (Zipkin)

Every HTTP request is traced end-to-end across all services using **Micrometer Brave** with B3 propagation.

**Open Zipkin UI:**
```
http://localhost:9411
```

**How to find a trace:**

1. Go to `http://localhost:9411`
2. Click **"Find a Trace"**
3. Select **Service Name** = `api-gateway` (or any specific service)
4. Click **"Run Query"**
5. Click any trace to see the full span waterfall across all services

> 💡 **Tip:** The `X-Correlation-Id` header in every API response can be used to cross-reference logs with traces.

---

## 10. View Metrics & Dashboards (Prometheus + Grafana)

### Prometheus

Raw metrics browser — query any metric directly:
```
http://localhost:9090
```

**Example queries to try:**
- `cloudkitchenx_orders_placed_total` — total orders placed
- `cloudkitchenx_payments_succeeded_total` — total payments completed
- `rate(http_server_requests_seconds_count[1m])` — request rate per second
- `jvm_memory_used_bytes{service="order-service"}` — memory usage

### Grafana

Pre-built business + infrastructure dashboard:
```
http://localhost:3000
```

| Field | Value |
|---|---|
| Username | `admin` |
| Password | `admin` |

**Navigate to the dashboard:**
1. Log in
2. Click **Dashboards** (left sidebar, grid icon)
3. Open **"CloudKitchenX Observability Overview"**

The dashboard shows:
- Orders placed / failed (counters)
- Payments succeeded / failed
- Outbox dispatch rate
- Saga duration histogram
- HTTP request rates and latencies per service
- JVM memory and CPU usage

---

## 11. Inspect SNS/SQS Queues (LocalStack)

LocalStack emulates AWS SNS/SQS locally. You can inspect topics and queues using `awslocal` inside the container:

```powershell
# List all SNS topics
docker exec cloudkitchenx-localstack awslocal sns list-topics

# List all SQS queues
docker exec cloudkitchenx-localstack awslocal sqs list-queues

# Check message count on a specific queue
docker exec cloudkitchenx-localstack awslocal sqs get-queue-attributes `
  --queue-url http://sqs.us-east-1.localhost.localstack.cloud:4566/000000000000/payment-requests-queue `
  --attribute-names ApproximateNumberOfMessages

# Peek at a message in a queue (non-destructive)
docker exec cloudkitchenx-localstack awslocal sqs receive-message `
  --queue-url http://sqs.us-east-1.localhost.localstack.cloud:4566/000000000000/notification-queue `
  --max-number-of-messages 1
```

**All queues bootstrapped by LocalStack:**

| Queue | Consumer |
|---|---|
| `user-registered-events-queue` | user-service |
| `payment-requests-queue` | payment-service |
| `payment-refund-requests-queue` | payment-service |
| `inventory-reservation-requests-queue` | restaurant-service |
| `order-events-queue` | delivery-service |
| `payment-events-queue` | order-service |
| `restaurant-events-queue` | order-service |
| `delivery-events-queue` | order-service |
| `notification-queue` | notification-service |

---

## 12. View Service Logs

```powershell
# Follow logs for a specific service
docker compose logs -f order-service
docker compose logs -f payment-service
docker compose logs -f api-gateway

# Follow logs for all services at once
docker compose logs -f

# Show last 100 lines for a service
docker compose logs --tail=100 delivery-service

# Show logs for multiple services
docker compose logs -f order-service payment-service restaurant-service
```

> 💡 **Tip:** Every log line includes the `X-Correlation-Id` — use it to trace a single request across all service logs.

---

## 13. Useful Actuator Endpoints

All services expose Spring Boot Actuator endpoints. Through the gateway:

| Endpoint | URL | Description |
|---|---|---|
| Health | `http://localhost:8080/api/actuator/health` | Overall health with DB + messaging status |
| Info | `http://localhost:8080/api/actuator/info` | App version, build info |
| Metrics index | `http://localhost:8080/api/actuator/metrics` | List all available metrics |
| Specific metric | `http://localhost:8080/api/actuator/metrics/cloudkitchenx.orders.placed` | Single metric with tags |
| Prometheus scrape | `http://localhost:8080/api/actuator/prometheus` | Full Prometheus-format dump |

Or hit individual services directly (no auth needed on actuator):

```powershell
# order-service metrics
Invoke-RestMethod "http://localhost:8084/actuator/metrics/cloudkitchenx.orders.placed"

# payment-service health
Invoke-RestMethod "http://localhost:8085/actuator/health"

# restaurant-service info
Invoke-RestMethod "http://localhost:8083/actuator/info"
```

---

## 14. Stop the Stack

```powershell
# Stop all containers (keeps volumes — data is preserved)
docker compose down

# Stop all containers AND delete all data volumes (clean slate)
docker compose down -v

# Stop only specific services
docker compose stop order-service payment-service
```

---

## 15. Troubleshooting

### Services are not starting

```powershell
# Check which containers failed
docker compose ps

# View startup logs for a failing service
docker compose logs identity-service
docker compose logs localstack
```

### LocalStack queues not created

LocalStack runs `01-bootstrap-messaging.sh` automatically on startup. If queues are missing:

```powershell
# Restart LocalStack
docker compose restart localstack

# Verify queues were created
docker exec cloudkitchenx-localstack awslocal sqs list-queues
```

### Order stuck in PAYMENT_REQUESTED state

The payment-service may not have consumed the SQS message yet. Check:

```powershell
# Check payment-service logs
docker compose logs -f payment-service

# Check if payment-requests-queue has messages stuck
docker exec cloudkitchenx-localstack awslocal sqs get-queue-attributes `
  --queue-url http://sqs.us-east-1.localhost.localstack.cloud:4566/000000000000/payment-requests-queue `
  --attribute-names ApproximateNumberOfMessages,ApproximateNumberOfMessagesNotVisible
```

### Manually trigger outbox dispatch

If events were written to the outbox but not dispatched to SNS:

```powershell
Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/platform/outbox/dispatch" `
  -Headers @{ Authorization = "Bearer $ownerToken" }
```

### JWT token expired

Tokens expire after 24 hours. Log in again to get a fresh token:

```powershell
$login = Invoke-RestMethod -Method POST `
  -Uri "http://localhost:8080/api/v1/auth/login" `
  -ContentType "application/json" `
  -Body '{
    "email": "customer@cloudkitchenx.dev",
    "password": "Password123!"
  }'

$customerToken = $login.data.accessToken
Write-Host "New token: $customerToken"
```

### Rate limit hit (429 errors)

If you see `429 Too Many Requests`, wait 60 seconds or restart Redis:

```powershell
docker compose restart redis
```

### Full reset (wipe everything and start fresh)

```powershell
docker compose down -v
.\mvnw.cmd clean package -DskipTests
docker compose up -d
```

---

## Quick Reference Card

```
┌─────────────────────────────────────────────────────────────┐
│                   CLOUDKITCHENX QUICK REFERENCE              │
├──────────────────────┬──────────────────────────────────────┤
│ Start stack          │ docker compose up -d                 │
│ Stop stack           │ docker compose down                  │
│ Stop + wipe data     │ docker compose down -v               │
│ Build all            │ .\mvnw.cmd clean package -DskipTests │
│ Run E2E verification │ powershell -ExecutionPolicy Bypass   │
│                      │  -File .\infrastructure\scripts\     │
│                      │  verify-extracted-saga.ps1           │
├──────────────────────┼──────────────────────────────────────┤
│ API Gateway          │ http://localhost:8080                │
│ Database (JDBC)      │ localhost:5432 / cloudkitchenx       │
│ Redis                │ localhost:6379                       │
│ LocalStack (AWS)     │ http://localhost:4566                │
│ Mailpit (emails)     │ http://localhost:8025                │
│ Zipkin (traces)      │ http://localhost:9411                │
│ Prometheus           │ http://localhost:9090                │
│ Grafana              │ http://localhost:3000  admin/admin   │
├──────────────────────┼──────────────────────────────────────┤
│ DB credentials       │ host: localhost:5432                 │
│                      │ db:   cloudkitchenx                  │
│                      │ user: cloudkitchenx                  │
│                      │ pass: cloudkitchenx_dev              │
└──────────────────────┴──────────────────────────────────────┘
```

