package org.dev.cloudkitchenx.order.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderSummary(
        UUID orderId,
        UUID customerUserId,
        UUID restaurantId,
        String idempotencyKey,
        OrderStatus orderStatus,
        OrderPaymentStatus paymentStatus,
        BigDecimal totalAmount,
        int lineItemCount,
        OrderEventType lastEventType,
        String failureReason,
        Instant createdAt,
        Instant updatedAt
) {
}

