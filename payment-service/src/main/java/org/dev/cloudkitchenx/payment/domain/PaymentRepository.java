package org.dev.cloudkitchenx.payment.domain;

import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository {

    PaymentRecord save(PaymentRecord paymentRecord);

    Optional<PaymentRecord> findById(UUID paymentId);

    Optional<PaymentRecord> findByOrderId(UUID orderId);

    Optional<PaymentRecord> findByIdempotencyKey(String idempotencyKey);
}

