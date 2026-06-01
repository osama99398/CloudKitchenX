package org.dev.cloudkitchenx.shared.events.restaurant;

import java.time.Instant;
import java.util.UUID;

public record InventoryReservationFailedEvent(
        UUID orderId,
        UUID restaurantId,
        UUID menuItemId,
        int requestedQuantity,
        String reasonCode,
        Instant occurredAt,
        String correlationId
) {
}

