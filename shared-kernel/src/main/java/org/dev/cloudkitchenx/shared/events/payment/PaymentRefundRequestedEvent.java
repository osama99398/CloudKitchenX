package org.dev.cloudkitchenx.shared.events.payment;

import java.time.Instant;
import java.util.UUID;

public record PaymentRefundRequestedEvent(
        UUID orderId,
        UUID paymentId,
        String reason,
        Instant occurredAt,
        String correlationId
) {
}

