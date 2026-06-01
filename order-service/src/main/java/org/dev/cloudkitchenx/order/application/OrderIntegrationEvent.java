package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.order.domain.OrderEventType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record OrderIntegrationEvent(
        UUID messageId,
        UUID eventId,
        UUID orderId,
        OrderEventType eventType,
        int eventVersion,
        String correlationId,
        String causationId,
        Map<String, Object> payload,
        Instant occurredAt
) {

    public static final String AGGREGATE_TYPE = "ORDER";
}

