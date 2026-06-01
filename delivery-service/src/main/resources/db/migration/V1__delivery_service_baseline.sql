CREATE SCHEMA IF NOT EXISTS deliveries;

CREATE TABLE IF NOT EXISTS deliveries.delivery_agents (
    agent_id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(40) NOT NULL,
    current_status VARCHAR(32) NOT NULL,
    last_assigned_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_delivery_agents_status
    ON deliveries.delivery_agents (current_status);

CREATE TABLE IF NOT EXISTS deliveries.delivery_assignments (
    assignment_id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    agent_id UUID,
    status VARCHAR(32) NOT NULL,
    estimated_delivery_time TIMESTAMP WITH TIME ZONE,
    assigned_at TIMESTAMP WITH TIME ZONE,
    dispatched_at TIMESTAMP WITH TIME ZONE,
    picked_up_at TIMESTAMP WITH TIME ZONE,
    delivered_at TIMESTAMP WITH TIME ZONE,
    failed_at TIMESTAMP WITH TIME ZONE,
    failure_reason VARCHAR(240),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_delivery_assignments_order_id UNIQUE (order_id),
    CONSTRAINT fk_delivery_assignments_agent FOREIGN KEY (agent_id)
        REFERENCES deliveries.delivery_agents (agent_id)
);

CREATE INDEX IF NOT EXISTS idx_delivery_assignments_order_id
    ON deliveries.delivery_assignments (order_id);

CREATE INDEX IF NOT EXISTS idx_delivery_assignments_agent_id
    ON deliveries.delivery_assignments (agent_id);

CREATE INDEX IF NOT EXISTS idx_delivery_assignments_status
    ON deliveries.delivery_assignments (status);

