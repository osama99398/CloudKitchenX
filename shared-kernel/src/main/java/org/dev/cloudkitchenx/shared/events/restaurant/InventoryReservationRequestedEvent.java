package org.dev.cloudkitchenx.shared.events.restaurant;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record InventoryReservationRequestedEvent(
        UUID orderId,
        UUID restaurantId,
        List<ReservationLine> lines,
        Instant occurredAt,
        String correlationId
) {
    public InventoryReservationRequestedEvent {
        lines = List.copyOf(lines);
    }

    public record ReservationLine(
            UUID menuItemId,
            int quantity
    ) {
    }
}

