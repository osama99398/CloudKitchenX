# 06 — Data Model

Entity relationships for each service's domain. All services share a single **PostgreSQL 16** database instance (dev), separated by table prefix / schema conventions.

---

## identity-service

```mermaid
erDiagram
    IDENTITY_USERS {
        uuid id PK
        string email UK
        string password_hash
        string role
        timestamp created_at
        timestamp updated_at
    }
```

---

## user-service

```mermaid
erDiagram
    USER_PROFILES {
        uuid id PK
        uuid identity_id UK
        string full_name
        string email
        string phone
        timestamp created_at
    }

    USER_ADDRESSES {
        uuid id PK
        uuid user_id FK
        string label
        string street
        string city
        string postcode
        string country
        boolean is_default
        timestamp created_at
    }

    USER_PROFILES ||--o{ USER_ADDRESSES : "has"
```

---

## restaurant-service

```mermaid
erDiagram
    RESTAURANTS {
        uuid id PK
        string name
        string description
        string address
        boolean active
        timestamp created_at
    }

    MENU_ITEMS {
        uuid id PK
        uuid restaurant_id FK
        string name
        string description
        decimal price
        boolean available
        timestamp created_at
    }

    INVENTORY_ITEMS {
        uuid id PK
        uuid restaurant_id FK
        uuid menu_item_id FK
        string sku
        int quantity_available
        int low_stock_threshold
        timestamp updated_at
    }

    INVENTORY_ADJUSTMENTS {
        uuid id PK
        uuid inventory_item_id FK
        int delta
        string reason
        timestamp created_at
    }

    RESTAURANTS ||--o{ MENU_ITEMS : "has"
    RESTAURANTS ||--o{ INVENTORY_ITEMS : "stocks"
    MENU_ITEMS ||--|| INVENTORY_ITEMS : "tracked by"
    INVENTORY_ITEMS ||--o{ INVENTORY_ADJUSTMENTS : "adjusted via"
```

---

## order-service

```mermaid
erDiagram
    PLACED_ORDERS {
        uuid id PK
        uuid user_id
        uuid restaurant_id
        string status
        decimal total_amount
        string delivery_address
        string idempotency_key UK
        timestamp placed_at
        timestamp updated_at
    }

    PLACED_ORDER_LINES {
        uuid id PK
        uuid order_id FK
        uuid menu_item_id
        string item_name
        int quantity
        decimal unit_price
        decimal line_total
    }

    ORDER_DOMAIN_EVENTS {
        uuid id PK
        uuid order_id FK
        string event_type
        jsonb payload
        timestamp occurred_at
    }

    ORDER_SUMMARY_VIEWS {
        uuid id PK
        uuid order_id UK
        string status
        decimal total_amount
        int item_count
        jsonb items_snapshot
        timestamp last_updated_at
    }

    OUTBOX_MESSAGES {
        uuid id PK
        uuid aggregate_id FK
        string aggregate_type
        string event_type
        jsonb payload
        boolean dispatched
        timestamp created_at
        timestamp dispatched_at
    }

    PLACED_ORDERS ||--o{ PLACED_ORDER_LINES : "contains"
    PLACED_ORDERS ||--o{ ORDER_DOMAIN_EVENTS : "emits"
    PLACED_ORDERS ||--|| ORDER_SUMMARY_VIEWS : "projected into"
    PLACED_ORDERS ||--o{ OUTBOX_MESSAGES : "queued via"
```

---

## payment-service

```mermaid
erDiagram
    PAYMENT_RECORDS {
        uuid id PK
        uuid order_id UK
        uuid user_id
        decimal amount
        string status
        string idempotency_key UK
        int retry_count
        timestamp created_at
        timestamp updated_at
    }

    PAYMENT_REFUND_RECORDS {
        uuid id PK
        uuid payment_id FK
        decimal refund_amount
        string reason
        timestamp refunded_at
    }

    PAYMENT_RECORDS ||--o{ PAYMENT_REFUND_RECORDS : "refunded via"
```

---

## delivery-service

```mermaid
erDiagram
    DELIVERY_AGENTS {
        uuid id PK
        string name
        string phone
        string status
        timestamp created_at
        timestamp updated_at
    }

    DELIVERY_ASSIGNMENTS {
        uuid id PK
        uuid order_id UK
        uuid agent_id FK
        string status
        timestamp assigned_at
        timestamp dispatched_at
        timestamp picked_up_at
        timestamp delivered_at
    }

    DELIVERY_AGENTS ||--o{ DELIVERY_ASSIGNMENTS : "handles"
```

---

## notification-service

```mermaid
erDiagram
    NOTIFICATION_RECORDS {
        uuid id PK
        uuid user_id
        string event_id UK
        string channel
        string template_key
        string status
        text rendered_body
        timestamp sent_at
        timestamp created_at
    }
```

---

## Cross-Service Relationships (Logical)

> These are logical relationships across service boundaries — not enforced by foreign keys in the database.

```mermaid
graph LR
    IS_USER["identity-service\nUSERS.id"]
    US_PROFILE["user-service\nUSER_PROFILES.identity_id"]
    OS_ORDER["order-service\nPLACED_ORDERS.user_id"]
    OS_ORDER_REST["order-service\nPLACED_ORDERS.restaurant_id"]
    RS_REST["restaurant-service\nRESTAURANTS.id"]
    PS_PAY["payment-service\nPAYMENT_RECORDS.order_id"]
    DS_DEL["delivery-service\nDELIVERY_ASSIGNMENTS.order_id"]
    NS_NOTIF["notification-service\nNOTIFICATION_RECORDS.user_id"]

    IS_USER -.->|"event: USER_REGISTERED\ncreates profile"| US_PROFILE
    US_PROFILE -.->|"user_id ref"| OS_ORDER
    RS_REST -.->|"restaurant_id ref"| OS_ORDER_REST
    OS_ORDER -.->|"order_id ref"| PS_PAY
    OS_ORDER -.->|"order_id ref"| DS_DEL
    US_PROFILE -.->|"user_id ref"| NS_NOTIF
```

