package org.dev.cloudkitchenx.shared.events.restaurant;

import java.time.Instant;
import java.util.UUID;

public record MenuUpdatedEvent(
        UUID restaurantId,
        UUID menuItemId,
        String changeType,
        Instant occurredAt,
        String correlationId
) {
}

