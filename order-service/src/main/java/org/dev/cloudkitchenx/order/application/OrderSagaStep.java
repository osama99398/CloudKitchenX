package org.dev.cloudkitchenx.order.application;

public enum OrderSagaStep {
    ORDER_CREATED,
    PAYMENT_REQUESTED,
    PAYMENT_COMPLETED,
    INVENTORY_RESERVATION_REQUESTED,
    INVENTORY_RESERVED,
    ORDER_CONFIRMED,
    COMPENSATED,
    FAILED
}

