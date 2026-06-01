package org.dev.cloudkitchenx.payment.infrastructure.persistence;

import org.dev.cloudkitchenx.payment.domain.PaymentRecord;
import org.dev.cloudkitchenx.payment.domain.PaymentRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaPaymentRepository implements PaymentRepository {

    private final SpringDataPaymentRepository springDataPaymentRepository;

    public JpaPaymentRepository(SpringDataPaymentRepository springDataPaymentRepository) {
        this.springDataPaymentRepository = springDataPaymentRepository;
    }

    @Override
    public PaymentRecord save(PaymentRecord paymentRecord) {
        PaymentRecordEntity entity = springDataPaymentRepository.findById(paymentRecord.paymentId())
                .orElse(new PaymentRecordEntity());
        entity.setPaymentId(paymentRecord.paymentId());
        entity.setOrderId(paymentRecord.orderId());
        entity.setIdempotencyKey(paymentRecord.idempotencyKey());
        entity.setAmount(paymentRecord.amount());
        entity.setStatus(paymentRecord.status());
        entity.setAttemptCount(paymentRecord.attemptCount());
        entity.setExternalReference(paymentRecord.externalReference());
        entity.setLastError(paymentRecord.lastError());
        entity.setCreatedAt(paymentRecord.createdAt());
        entity.setUpdatedAt(paymentRecord.updatedAt());
        return toDomain(springDataPaymentRepository.save(entity));
    }

    @Override
    public Optional<PaymentRecord> findById(UUID paymentId) {
        return springDataPaymentRepository.findById(paymentId).map(this::toDomain);
    }

    @Override
    public Optional<PaymentRecord> findByOrderId(UUID orderId) {
        return springDataPaymentRepository.findByOrderId(orderId).map(this::toDomain);
    }

    @Override
    public Optional<PaymentRecord> findByIdempotencyKey(String idempotencyKey) {
        return springDataPaymentRepository.findByIdempotencyKey(idempotencyKey).map(this::toDomain);
    }

    private PaymentRecord toDomain(PaymentRecordEntity entity) {
        return new PaymentRecord(
                entity.getPaymentId(),
                entity.getOrderId(),
                entity.getIdempotencyKey(),
                entity.getAmount(),
                entity.getStatus(),
                entity.getAttemptCount(),
                entity.getExternalReference(),
                entity.getLastError(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}

