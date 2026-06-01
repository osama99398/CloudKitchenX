package org.dev.cloudkitchenx.payment.application;

import org.dev.cloudkitchenx.payment.domain.PaymentRecord;
import org.dev.cloudkitchenx.payment.domain.PaymentRepository;
import org.dev.cloudkitchenx.payment.domain.PaymentSimulationMode;
import org.dev.cloudkitchenx.payment.domain.PaymentStatus;
import org.dev.cloudkitchenx.shared.events.payment.PaymentCompletedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundedEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentApplicationService {

    private final PaymentRepository paymentRepository;
    private final PaymentAuthorizationRetryService paymentAuthorizationRetryService;
    private final PaymentEventPublisher paymentEventPublisher;
    private final PaymentMetrics paymentMetrics;

    public PaymentApplicationService(PaymentRepository paymentRepository,
                                     PaymentAuthorizationRetryService paymentAuthorizationRetryService,
                                     PaymentEventPublisher paymentEventPublisher,
                                     PaymentMetrics paymentMetrics) {
        this.paymentRepository = paymentRepository;
        this.paymentAuthorizationRetryService = paymentAuthorizationRetryService;
        this.paymentEventPublisher = paymentEventPublisher;
        this.paymentMetrics = paymentMetrics;
    }

    @Transactional
    public PaymentRecord processPayment(UUID orderId,
                                        String idempotencyKey,
                                        BigDecimal amount,
                                        PaymentSimulationMode simulationMode) {
        PaymentRecord existingPayment = paymentRepository.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existingPayment != null) {
            if (!existingPayment.orderId().equals(orderId)) {
                throw new DomainException("PAYMENT_IDEMPOTENCY_KEY_REUSED",
                        "The idempotency key is already associated with another order.", HttpStatus.CONFLICT);
            }
            return existingPayment;
        }

        PaymentRecord paymentRecord = new PaymentRecord(
                UUID.randomUUID(),
                orderId,
                idempotencyKey,
                amount,
                PaymentStatus.PENDING,
                0,
                null,
                null,
                Instant.now(),
                Instant.now()
        );
        paymentRecord = paymentRepository.save(paymentRecord);

        PaymentRecord processedPayment = paymentAuthorizationRetryService.authorizePayment(paymentRecord, simulationMode);
        publishPaymentOutcome(processedPayment);
        return processedPayment;
    }

    @Transactional
    public PaymentRecord refundPayment(UUID orderId, String reason) {
        PaymentRecord paymentRecord = paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new DomainException("PAYMENT_NOT_FOUND",
                        "Payment record was not found for the order.", HttpStatus.NOT_FOUND));

        if (paymentRecord.status() != PaymentStatus.AUTHORIZED) {
            return paymentRecord;
        }

        PaymentRecord refundedPayment = paymentRepository.save(paymentRecord.refund(reason));
        paymentEventPublisher.publishPaymentRefunded(new PaymentRefundedEvent(
                refundedPayment.orderId(),
                refundedPayment.paymentId(),
                reason,
                Instant.now(),
                CorrelationContext.current()
        ));
        return refundedPayment;
    }

    @Transactional(readOnly = true)
    public PaymentRecord getPaymentForOrder(UUID orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new DomainException("PAYMENT_NOT_FOUND",
                        "Payment record was not found for the order.", HttpStatus.NOT_FOUND));
    }

    private void publishPaymentOutcome(PaymentRecord paymentRecord) {
        if (paymentRecord.status() == PaymentStatus.AUTHORIZED) {
            paymentEventPublisher.publishPaymentCompleted(new PaymentCompletedEvent(
                    paymentRecord.orderId(),
                    paymentRecord.paymentId(),
                    paymentRecord.amount(),
                    paymentRecord.attemptCount(),
                    paymentRecord.externalReference(),
                    Instant.now(),
                    CorrelationContext.current()
            ));
            incrementAfterCommit(paymentMetrics::incrementPaymentsSucceeded);
            return;
        }

        if (paymentRecord.status() == PaymentStatus.FAILED) {
            paymentEventPublisher.publishPaymentFailed(new PaymentFailedEvent(
                    paymentRecord.orderId(),
                    paymentRecord.paymentId(),
                    paymentRecord.amount(),
                    paymentRecord.attemptCount(),
                    paymentRecord.lastError(),
                    Instant.now(),
                    CorrelationContext.current()
            ));
        }
    }

    private void incrementAfterCommit(Runnable runnable) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runnable.run();
                }
            });
            return;
        }

        runnable.run();
    }
}

