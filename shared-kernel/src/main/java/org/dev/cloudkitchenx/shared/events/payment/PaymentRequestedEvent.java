package org.dev.cloudkitchenx.shared.events.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentRequestedEvent(
        UUID orderId,
        String idempotencyKey,
        BigDecimal amount,
        String simulationMode,
        Instant occurredAt,
        String correlationId
) {
}

