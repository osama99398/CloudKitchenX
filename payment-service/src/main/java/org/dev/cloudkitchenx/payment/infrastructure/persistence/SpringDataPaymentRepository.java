package org.dev.cloudkitchenx.payment.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataPaymentRepository extends JpaRepository<PaymentRecordEntity, UUID> {

    Optional<PaymentRecordEntity> findByOrderId(UUID orderId);

    Optional<PaymentRecordEntity> findByIdempotencyKey(String idempotencyKey);
}

