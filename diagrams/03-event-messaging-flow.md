# 03 — Event Messaging Flow (Async SNS/SQS)

All asynchronous communication in CloudKitchenX uses **AWS SNS** for fan-out publishing and **AWS SQS** for per-consumer queuing, backed locally by **LocalStack**.

## Complete Event Flow

```mermaid
flowchart TD
    subgraph identity["identity-service"]
        IS_PUB["SNS Publisher"]
    end

    subgraph user["user-service"]
        US_CON["SQS Consumer"]
    end

    subgraph order["order-service"]
        OS_PUB["SNS Publisher (x4 topics)"]
        OS_CON["SQS Consumer (x3 queues)"]
    end

    subgraph payment["payment-service"]
        PS_CON["SQS Consumer (x2 queues)"]
        PS_PUB["SNS Publisher"]
    end

    subgraph restaurant["restaurant-service"]
        RS_CON["SQS Consumer"]
        RS_PUB["SNS Publisher"]
    end

    subgraph delivery["delivery-service"]
        DS_CON["SQS Consumer"]
        DS_PUB["SNS Publisher"]
    end

    subgraph notification["notification-service"]
        NS_CON["SQS Consumer"]
    end

    subgraph LocalStack["LocalStack — SNS Topics & SQS Queues"]
        T_UR["SNS: user-registered-events"]
        Q_UR["SQS: user-registered-events-queue"]

        T_PR["SNS: payment-requests"]
        Q_PR["SQS: payment-requests-queue"]

        T_PRF["SNS: payment-refund-requests"]
        Q_PRF["SQS: payment-refund-requests-queue"]

        T_IR["SNS: inventory-reservation-requests"]
        Q_IR["SQS: inventory-reservation-requests-queue"]

        T_OE["SNS: order-events"]
        Q_OE["SQS: order-events-queue"]

        T_PE["SNS: payment-events"]
        Q_PE["SQS: payment-events-queue"]

        T_RE["SNS: restaurant-events"]
        Q_RE["SQS: restaurant-events-queue"]

        T_DE["SNS: delivery-events"]
        Q_DE["SQS: delivery-events-queue"]

        Q_NQ["SQS: notification-queue"]

        T_UR --> Q_UR
        T_PR --> Q_PR
        T_PRF --> Q_PRF
        T_IR --> Q_IR
        T_OE --> Q_OE
        T_PE --> Q_PE
        T_RE --> Q_RE
        T_DE --> Q_DE
    end

    IS_PUB -->|USER_REGISTERED| T_UR
    Q_UR -->|consume| US_CON

    OS_PUB -->|PAYMENT_REQUESTED| T_PR
    OS_PUB -->|PAYMENT_REFUND_REQUESTED| T_PRF
    OS_PUB -->|INVENTORY_RESERVATION_REQUESTED| T_IR
    OS_PUB -->|ORDER_CONFIRMED / ORDER_CANCELLED| T_OE

    Q_PR -->|consume| PS_CON
    Q_PRF -->|consume| PS_CON

    Q_IR -->|consume| RS_CON
    Q_OE -->|consume| DS_CON

    PS_PUB -->|PAYMENT_COMPLETED\nPAYMENT_FAILED\nPAYMENT_REFUNDED| T_PE
    RS_PUB -->|INVENTORY_RESERVED\nINVENTORY_RESERVATION_FAILED| T_RE
    DS_PUB -->|DELIVERY_ASSIGNED\nDELIVERY_COMPLETED| T_DE

    Q_PE -->|consume| OS_CON
    Q_RE -->|consume| OS_CON
    Q_DE -->|consume| OS_CON

    OS_PUB -->|order events| Q_NQ
    PS_PUB -->|payment events| Q_NQ
    DS_PUB -->|delivery events| Q_NQ

    Q_NQ -->|consume| NS_CON
```

## Event Catalogue

| Event | Producer | Consumer(s) | Description |
|---|---|---|---|
| `USER_REGISTERED` | identity-service | user-service | Triggers user profile creation |
| `PAYMENT_REQUESTED` | order-service | payment-service | Initiates payment processing |
| `PAYMENT_COMPLETED` | payment-service | order-service | Advances saga to inventory reservation |
| `PAYMENT_FAILED` | payment-service | order-service | Cancels the saga |
| `PAYMENT_REFUND_REQUESTED` | order-service | payment-service | Triggers refund on compensation |
| `PAYMENT_REFUNDED` | payment-service | order-service | Completes compensation, order → CANCELLED |
| `INVENTORY_RESERVATION_REQUESTED` | order-service | restaurant-service | Reserves stock for order items |
| `INVENTORY_RESERVED` | restaurant-service | order-service | Advances order → RESTAURANT_CONFIRMED |
| `INVENTORY_RESERVATION_FAILED` | restaurant-service | order-service | Triggers compensation (refund) |
| `ORDER_CONFIRMED` | order-service | delivery-service, notification-service | Triggers delivery assignment |
| `ORDER_CANCELLED` | order-service | notification-service | Notifies user of cancellation |
| `DELIVERY_ASSIGNED` | delivery-service | order-service, notification-service | Updates order delivery status |
| `DELIVERY_COMPLETED` | delivery-service | order-service, notification-service | Closes the order lifecycle |

