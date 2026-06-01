package org.dev.cloudkitchenx.payment.application;

import org.dev.cloudkitchenx.shared.events.payment.PaymentCompletedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundedEvent;

public interface PaymentEventPublisher {

    void publishPaymentCompleted(PaymentCompletedEvent event);

    void publishPaymentFailed(PaymentFailedEvent event);

    void publishPaymentRefunded(PaymentRefundedEvent event);
}

