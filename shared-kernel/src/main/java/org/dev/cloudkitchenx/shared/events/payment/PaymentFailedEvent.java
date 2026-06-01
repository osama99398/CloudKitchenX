package org.dev.cloudkitchenx.shared.events.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentFailedEvent(
        UUID orderId,
        UUID paymentId,
        BigDecimal amount,
        int attemptCount,
        String reasonCode,
        Instant occurredAt,
        String correlationId
) {
}

