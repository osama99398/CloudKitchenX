package org.dev.cloudkitchenx.shared.events.delivery;

import java.time.Instant;
import java.util.UUID;

public record OrderDeliveredEvent(
        UUID assignmentId,
        UUID orderId,
        UUID agentId,
        Instant deliveredAt,
        String correlationId
) {
}

