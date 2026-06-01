package org.dev.cloudkitchenx.order.domain;

public enum OrderStatus {
    CREATED,
    PAYMENT_PENDING,
    PAYMENT_COMPLETED,
    RESTAURANT_CONFIRMED,
    AGENT_ASSIGNED,
    DISPATCHED,
    PICKED_UP,
    DELIVERED,
    FAILED,
    CANCELLED
}

