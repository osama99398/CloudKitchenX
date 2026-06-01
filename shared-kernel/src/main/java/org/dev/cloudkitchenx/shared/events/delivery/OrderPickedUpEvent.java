package org.dev.cloudkitchenx.shared.events.delivery;

import java.time.Instant;
import java.util.UUID;

public record OrderPickedUpEvent(
        UUID assignmentId,
        UUID orderId,
        UUID agentId,
        Instant pickedUpAt,
        String correlationId
) {
}

