package org.dev.cloudkitchenx.shared.events.restaurant;

import java.time.Instant;
import java.util.UUID;

public record InventoryReservedEvent(
        UUID orderId,
        UUID restaurantId,
        UUID inventoryItemId,
        UUID menuItemId,
        int reservedQuantity,
        int remainingQuantity,
        Instant occurredAt,
        String correlationId
) {
}

