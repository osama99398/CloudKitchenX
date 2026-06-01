package org.dev.cloudkitchenx.shared.events.delivery;

import java.time.Instant;
import java.util.UUID;

public record OrderDispatchedEvent(
        UUID assignmentId,
        UUID orderId,
        UUID agentId,
        Instant dispatchedAt,
        String correlationId
) {
}

