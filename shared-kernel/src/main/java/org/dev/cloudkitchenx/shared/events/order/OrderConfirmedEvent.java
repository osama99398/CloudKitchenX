package org.dev.cloudkitchenx.shared.events.order;

import java.time.Instant;
import java.util.UUID;

public record OrderConfirmedEvent(
        UUID orderId,
        UUID customerUserId,
        UUID restaurantId,
        Instant occurredAt,
        String correlationId
) {
}

