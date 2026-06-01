# 04 — Order Saga (Choreography-Based)

The `order-service` implements a **choreography-based distributed saga**.  
There is no central orchestrator — each service reacts to events and publishes the next event in the chain.

---

## Happy Path — Successful Order Placement

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant GW as api-gateway
    participant OS as order-service
    participant RS as restaurant-service
    participant PS as payment-service
    participant DS as delivery-service
    participant NS as notification-service
    participant SNS_SQS as LocalStack (SNS/SQS)

    Client->>GW: POST /api/v1/orders (JWT)
    GW->>GW: Validate JWT, inject X-User-Id / X-User-Role
    GW->>OS: POST /v1/orders

    OS->>RS: GET /v1/restaurants/{id} (validate restaurant + menu)
    RS-->>OS: 200 OK (restaurant & menu details)

    OS->>OS: Create order (state = PENDING)
    OS->>OS: Persist OrderDomainEvent(ORDER_PLACED)
    OS->>OS: Write PAYMENT_REQUESTED to outbox

    OS->>SNS_SQS: Publish PAYMENT_REQUESTED → payment-requests topic
    OS-->>GW: 201 Created (orderId)
    GW-->>Client: 201 Created (orderId)

    SNS_SQS->>PS: Deliver PAYMENT_REQUESTED from payment-requests-queue
    PS->>PS: Process payment (idempotency key check)
    PS->>PS: Save payment record (state = COMPLETED)
    PS->>SNS_SQS: Publish PAYMENT_COMPLETED → payment-events topic

    SNS_SQS->>OS: Deliver PAYMENT_COMPLETED from payment-events-queue
    OS->>OS: Update order state → PAYMENT_COMPLETED
    OS->>OS: Persist OrderDomainEvent(PAYMENT_COMPLETED)
    OS->>SNS_SQS: Publish INVENTORY_RESERVATION_REQUESTED → inventory-reservation-requests topic

    SNS_SQS->>RS: Deliver INVENTORY_RESERVATION_REQUESTED from inventory-reservation-requests-queue
    RS->>RS: Deduct inventory stock
    RS->>SNS_SQS: Publish INVENTORY_RESERVED → restaurant-events topic

    SNS_SQS->>OS: Deliver INVENTORY_RESERVED from restaurant-events-queue
    OS->>OS: Update order state → RESTAURANT_CONFIRMED
    OS->>OS: Persist OrderDomainEvent(RESTAURANT_CONFIRMED)
    OS->>SNS_SQS: Publish ORDER_CONFIRMED → order-events topic

    SNS_SQS->>DS: Deliver ORDER_CONFIRMED from order-events-queue
    DS->>DS: Assign next available delivery agent
    DS->>SNS_SQS: Publish DELIVERY_ASSIGNED → delivery-events topic

    SNS_SQS->>OS: Deliver DELIVERY_ASSIGNED from delivery-events-queue
    OS->>OS: Update order state → DELIVERY_ASSIGNED

    SNS_SQS->>NS: Deliver ORDER_CONFIRMED / DELIVERY_ASSIGNED from notification-queue
    NS->>NS: Render email template
    NS->>NS: Send email via SMTP (Mailpit in dev)
    NS->>NS: Persist notification history
```

---

## Compensation Path — Inventory Reservation Failure

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant GW as api-gateway
    participant OS as order-service
    participant RS as restaurant-service
    participant PS as payment-service
    participant NS as notification-service
    participant SNS_SQS as LocalStack (SNS/SQS)

    Client->>GW: POST /api/v1/orders (JWT)
    GW->>OS: POST /v1/orders
    OS->>RS: GET /v1/restaurants/{id}
    RS-->>OS: 200 OK
    OS->>OS: Create order (state = PENDING)
    OS->>SNS_SQS: Publish PAYMENT_REQUESTED
    OS-->>GW: 201 Created
    GW-->>Client: 201 Created

    SNS_SQS->>PS: Deliver PAYMENT_REQUESTED
    PS->>PS: Process payment → COMPLETED
    PS->>SNS_SQS: Publish PAYMENT_COMPLETED

    SNS_SQS->>OS: Deliver PAYMENT_COMPLETED
    OS->>OS: state → PAYMENT_COMPLETED
    OS->>SNS_SQS: Publish INVENTORY_RESERVATION_REQUESTED

    SNS_SQS->>RS: Deliver INVENTORY_RESERVATION_REQUESTED
    RS->>RS: ❌ Insufficient stock
    RS->>SNS_SQS: Publish INVENTORY_RESERVATION_FAILED

    SNS_SQS->>OS: Deliver INVENTORY_RESERVATION_FAILED
    OS->>OS: state → INVENTORY_FAILED
    OS->>OS: Persist OrderDomainEvent(INVENTORY_FAILED)
    OS->>SNS_SQS: Publish PAYMENT_REFUND_REQUESTED ← compensation begins

    SNS_SQS->>PS: Deliver PAYMENT_REFUND_REQUESTED from payment-refund-requests-queue
    PS->>PS: Process refund
    PS->>SNS_SQS: Publish PAYMENT_REFUNDED

    SNS_SQS->>OS: Deliver PAYMENT_REFUNDED
    OS->>OS: state → CANCELLED
    OS->>OS: Persist OrderDomainEvent(CANCELLED)
    OS->>SNS_SQS: Publish ORDER_CANCELLED

    SNS_SQS->>NS: Deliver ORDER_CANCELLED from notification-queue
    NS->>NS: Send cancellation email to user
```

---

## Order State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING : Order placed

    PENDING --> PAYMENT_REQUESTED : PAYMENT_REQUESTED published
    PAYMENT_REQUESTED --> PAYMENT_COMPLETED : PAYMENT_COMPLETED received
    PAYMENT_REQUESTED --> CANCELLED : PAYMENT_FAILED received

    PAYMENT_COMPLETED --> INVENTORY_RESERVATION_REQUESTED : INVENTORY_RESERVATION_REQUESTED published
    INVENTORY_RESERVATION_REQUESTED --> RESTAURANT_CONFIRMED : INVENTORY_RESERVED received
    INVENTORY_RESERVATION_REQUESTED --> INVENTORY_FAILED : INVENTORY_RESERVATION_FAILED received

    INVENTORY_FAILED --> REFUND_REQUESTED : PAYMENT_REFUND_REQUESTED published
    REFUND_REQUESTED --> CANCELLED : PAYMENT_REFUNDED received

    RESTAURANT_CONFIRMED --> DELIVERY_ASSIGNED : DELIVERY_ASSIGNED received
    DELIVERY_ASSIGNED --> DISPATCHED : Delivery status updated
    DISPATCHED --> PICKED_UP : Delivery status updated
    PICKED_UP --> DELIVERED : Delivery status updated

    DELIVERED --> [*]
    CANCELLED --> [*]
```

---

## Outbox Pattern

The `order-service` uses an **outbox table** to guarantee at-least-once event delivery even if the SNS publish call fails after the database commit.

```mermaid
flowchart LR
    A["1. Begin DB transaction"] --> B["2. Save order state change"]
    B --> C["3. Write event to outbox_messages table"]
    C --> D["4. Commit transaction"]
    D --> E["5. Outbox dispatcher reads unpublished messages"]
    E --> F["6. Publish to SNS topic"]
    F --> G["7. Mark outbox message as dispatched"]
```

> Replay endpoint: `POST /api/v1/orders/{orderId}/summary/replay`  
> Manual outbox dispatch: `POST /api/v1/platform/outbox/dispatch`

