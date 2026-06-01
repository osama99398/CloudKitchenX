package org.dev.cloudkitchenx.order.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PlacedOrder(
        UUID orderId,
        UUID customerUserId,
        UUID restaurantId,
        String idempotencyKey,
        OrderStatus status,
        UUID paymentId,
        String failureReason,
        BigDecimal totalAmount,
        List<OrderLine> orderLines,
        Instant createdAt,
        Instant updatedAt
) {

    public PlacedOrder transitionTo(OrderStatus nextStatus, UUID nextPaymentId, String nextFailureReason) {
        return new PlacedOrder(
                orderId,
                customerUserId,
                restaurantId,
                idempotencyKey,
                nextStatus,
                nextPaymentId,
                nextFailureReason,
                totalAmount,
                orderLines,
                createdAt,
                Instant.now()
        );
    }

    public record OrderLine(
            UUID menuItemId,
            String itemName,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal
    ) {
    }
}

