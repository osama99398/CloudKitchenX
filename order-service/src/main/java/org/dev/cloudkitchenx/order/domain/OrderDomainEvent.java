package org.dev.cloudkitchenx.order.domain;

import java.time.Instant;
import java.util.UUID;

public record OrderDomainEvent(
        UUID eventId,
        UUID orderId,
        OrderEventType eventType,
        int eventVersion,
        String correlationId,
        String causationId,
        String payload,
        Instant occurredAt
) {
}

