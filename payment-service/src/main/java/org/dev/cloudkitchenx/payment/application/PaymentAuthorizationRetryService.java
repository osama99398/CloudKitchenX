package org.dev.cloudkitchenx.payment.application;

import io.github.resilience4j.retry.annotation.Retry;
import org.dev.cloudkitchenx.payment.domain.PaymentRecord;
import org.dev.cloudkitchenx.payment.domain.PaymentRepository;
import org.dev.cloudkitchenx.payment.domain.PaymentSimulationMode;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class PaymentAuthorizationRetryService {

    private final PaymentRepository paymentRepository;

    public PaymentAuthorizationRetryService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Retry(name = "payment-gateway", fallbackMethod = "authorizePaymentFallback")
    public PaymentRecord authorizePayment(PaymentRecord paymentRecord, PaymentSimulationMode simulationMode) {
        PaymentRecord currentPayment = paymentRepository.findById(paymentRecord.paymentId()).orElse(paymentRecord);
        int nextAttempt = currentPayment.attemptCount() + 1;
        if (shouldFail(simulationMode, nextAttempt)) {
            PaymentRecord failedPayment = paymentRepository.save(currentPayment.withAttemptFailure(
                    nextAttempt,
                    "Simulated payment gateway failure on attempt " + nextAttempt + "."
            ));
            throw new SimulatedPaymentGatewayException(failedPayment.lastError());
        }

        return paymentRepository.save(currentPayment.authorize(
                nextAttempt,
                "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase()
        ));
    }

    @SuppressWarnings("unused")
    private PaymentRecord authorizePaymentFallback(PaymentRecord paymentRecord,
                                                   PaymentSimulationMode simulationMode,
                                                   SimulatedPaymentGatewayException exception) {
        return paymentRepository.findById(paymentRecord.paymentId())
                .orElseGet(() -> paymentRepository.save(paymentRecord.withAttemptFailure(
                        paymentRecord.attemptCount() + 1,
                        exception.getMessage()
                )));
    }

    private boolean shouldFail(PaymentSimulationMode simulationMode, int attempt) {
        return switch (simulationMode) {
            case SUCCESS -> false;
            case FAIL_ONCE_THEN_SUCCEED -> attempt == 1;
            case ALWAYS_FAIL -> true;
        };
    }
}

