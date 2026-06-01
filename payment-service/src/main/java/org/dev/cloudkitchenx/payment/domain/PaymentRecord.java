package org.dev.cloudkitchenx.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentRecord(
        UUID paymentId,
        UUID orderId,
        String idempotencyKey,
        BigDecimal amount,
        PaymentStatus status,
        int attemptCount,
        String externalReference,
        String lastError,
        Instant createdAt,
        Instant updatedAt
) {

    public PaymentRecord withAttemptFailure(int nextAttempt, String errorMessage) {
        return new PaymentRecord(
                paymentId,
                orderId,
                idempotencyKey,
                amount,
                PaymentStatus.FAILED,
                nextAttempt,
                externalReference,
                errorMessage,
                createdAt,
                Instant.now()
        );
    }

    public PaymentRecord authorize(int nextAttempt, String paymentReference) {
        return new PaymentRecord(
                paymentId,
                orderId,
                idempotencyKey,
                amount,
                PaymentStatus.AUTHORIZED,
                nextAttempt,
                paymentReference,
                null,
                createdAt,
                Instant.now()
        );
    }

    public PaymentRecord refund(String reason) {
        return new PaymentRecord(
                paymentId,
                orderId,
                idempotencyKey,
                amount,
                PaymentStatus.REFUNDED,
                attemptCount,
                externalReference,
                reason,
                createdAt,
                Instant.now()
        );
    }
}

