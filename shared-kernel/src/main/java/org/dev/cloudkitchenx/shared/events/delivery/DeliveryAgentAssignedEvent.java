package org.dev.cloudkitchenx.shared.events.delivery;

import java.time.Instant;
import java.util.UUID;

public record DeliveryAgentAssignedEvent(
        UUID assignmentId,
        UUID orderId,
        UUID agentId,
        String agentName,
        String agentPhone,
        Instant estimatedDeliveryTime,
        Instant assignedAt,
        String correlationId
) {
}

