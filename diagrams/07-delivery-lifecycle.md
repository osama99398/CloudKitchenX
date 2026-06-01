# 07 — Delivery Lifecycle

The `delivery-service` manages delivery agents and the full lifecycle of a delivery assignment from order confirmation to doorstep delivery.

---

## Delivery Assignment State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING : ORDER_CONFIRMED event received

    PENDING --> AGENT_ASSIGNED : Available agent found\n(round-robin selection)
    PENDING --> FAILED : No available agent

    AGENT_ASSIGNED --> DISPATCHED : PUT .../status {status: DISPATCHED}
    AGENT_ASSIGNED --> FAILED : Agent cancels assignment

    DISPATCHED --> PICKED_UP : PUT .../status {status: PICKED_UP}

    PICKED_UP --> DELIVERED : PUT .../status {status: DELIVERED}
    PICKED_UP --> FAILED : Delivery failed

    DELIVERED --> [*] : Agent released → AVAILABLE
    FAILED --> [*] : Agent released → AVAILABLE
```

---

## Agent Status Lifecycle

```mermaid
stateDiagram-v2
    [*] --> AVAILABLE : Agent registered\n(POST /v1/delivery-agents)

    AVAILABLE --> ASSIGNED : Delivery assignment created

    ASSIGNED --> AVAILABLE : Assignment completed (DELIVERED)\nor failed
```

---

## Delivery Assignment Sequence

```mermaid
sequenceDiagram
    autonumber
    participant OS as order-service
    participant SNS as LocalStack SNS/SQS
    participant DS as delivery-service
    participant Agent as Delivery Agent (client)
    participant NS as notification-service

    OS->>SNS: Publish ORDER_CONFIRMED → order-events topic
    SNS->>DS: Deliver ORDER_CONFIRMED from order-events-queue

    DS->>DS: Find next AVAILABLE agent (round-robin)
    DS->>DS: Create DeliveryAssignment (status = AGENT_ASSIGNED)
    DS->>DS: Update agent status → ASSIGNED
    DS->>SNS: Publish DELIVERY_ASSIGNED → delivery-events topic

    SNS->>OS: Deliver DELIVERY_ASSIGNED from delivery-events-queue
    OS->>OS: Update order state → DELIVERY_ASSIGNED

    SNS->>NS: Deliver DELIVERY_ASSIGNED from notification-queue
    NS->>NS: Send "Your order is on the way!" email

    Agent->>DS: PUT /v1/deliveries/{assignmentId}/status { status: DISPATCHED }
    DS->>DS: Update assignment → DISPATCHED

    Agent->>DS: PUT /v1/deliveries/{assignmentId}/status { status: PICKED_UP }
    DS->>DS: Update assignment → PICKED_UP

    Agent->>DS: PUT /v1/deliveries/{assignmentId}/status { status: DELIVERED }
    DS->>DS: Update assignment → DELIVERED
    DS->>DS: Release agent → AVAILABLE
    DS->>SNS: Publish DELIVERY_COMPLETED → delivery-events topic

    SNS->>OS: Deliver DELIVERY_COMPLETED
    OS->>OS: Update order → DELIVERED

    SNS->>NS: Deliver DELIVERY_COMPLETED from notification-queue
    NS->>NS: Send "Order delivered!" email
```

---

## API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/v1/delivery-agents` | Register a new delivery agent |
| `GET` | `/api/v1/delivery-agents` | List all delivery agents with current status |
| `POST` | `/api/v1/deliveries` | Manually create a delivery assignment |
| `GET` | `/api/v1/deliveries/{orderId}` | Get delivery assignment for an order |
| `PUT` | `/api/v1/deliveries/{assignmentId}/status` | Advance delivery status |

