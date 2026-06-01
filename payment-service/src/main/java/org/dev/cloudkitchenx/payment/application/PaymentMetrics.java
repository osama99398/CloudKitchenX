package org.dev.cloudkitchenx.payment.application;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class PaymentMetrics {

    private final Counter paymentsSucceeded;

    public PaymentMetrics(MeterRegistry meterRegistry) {
        this.paymentsSucceeded = Counter.builder("cloudkitchenx_payments_succeeded_total")
                .description("Total number of authorized payments")
                .register(meterRegistry);
    }

    public void incrementPaymentsSucceeded() {
        paymentsSucceeded.increment();
    }
}

