CREATE SCHEMA IF NOT EXISTS orders;

CREATE TABLE IF NOT EXISTS orders.placed_orders (
    order_id UUID PRIMARY KEY,
    customer_user_id UUID NOT NULL,
    restaurant_id UUID NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL UNIQUE,
    status VARCHAR(50) NOT NULL,
    payment_id UUID,
    failure_reason VARCHAR(512),
    total_amount NUMERIC(19,4) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS orders.placed_order_lines (
    order_id UUID NOT NULL,
    menu_item_id UUID NOT NULL,
    item_name VARCHAR(120) NOT NULL,
    quantity INTEGER NOT NULL,
    unit_price NUMERIC(19,4) NOT NULL,
    line_total NUMERIC(19,4) NOT NULL,
    CONSTRAINT fk_placed_order_lines_order FOREIGN KEY (order_id)
        REFERENCES orders.placed_orders (order_id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_placed_order_lines_order_id
    ON orders.placed_order_lines (order_id);

CREATE TABLE IF NOT EXISTS orders.order_domain_events (
    event_id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    event_version INTEGER NOT NULL,
    correlation_id VARCHAR(255) NOT NULL,
    causation_id VARCHAR(255),
    payload TEXT NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_order_domain_events_order_id
    ON orders.order_domain_events (order_id);

CREATE INDEX IF NOT EXISTS idx_order_domain_events_event_type
    ON orders.order_domain_events (event_type);

CREATE TABLE IF NOT EXISTS orders.order_summary_views (
    order_id UUID PRIMARY KEY,
    customer_user_id UUID NOT NULL,
    restaurant_id UUID NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    order_status VARCHAR(50) NOT NULL,
    payment_status VARCHAR(50) NOT NULL,
    total_amount NUMERIC(19,4) NOT NULL,
    line_item_count INTEGER NOT NULL,
    last_event_type VARCHAR(60) NOT NULL,
    failure_reason VARCHAR(512),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_order_summary_customer_user_id
    ON orders.order_summary_views (customer_user_id);

