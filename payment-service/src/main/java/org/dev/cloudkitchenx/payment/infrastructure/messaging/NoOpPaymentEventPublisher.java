package org.dev.cloudkitchenx.payment.infrastructure.messaging;

import org.dev.cloudkitchenx.payment.application.PaymentEventPublisher;
import org.dev.cloudkitchenx.shared.events.payment.PaymentCompletedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpPaymentEventPublisher implements PaymentEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(NoOpPaymentEventPublisher.class);

    @Override
    public void publishPaymentCompleted(PaymentCompletedEvent event) {
        logger.info("Skipping PAYMENT_COMPLETED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishPaymentFailed(PaymentFailedEvent event) {
        logger.info("Skipping PAYMENT_FAILED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishPaymentRefunded(PaymentRefundedEvent event) {
        logger.info("Skipping PAYMENT_REFUNDED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }
}

