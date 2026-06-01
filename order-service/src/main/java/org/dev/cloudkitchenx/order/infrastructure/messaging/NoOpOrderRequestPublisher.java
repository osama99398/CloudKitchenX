package org.dev.cloudkitchenx.order.infrastructure.messaging;

import org.dev.cloudkitchenx.order.application.OrderRequestPublisher;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRequestedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundRequestedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationRequestedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpOrderRequestPublisher implements OrderRequestPublisher {

    private static final Logger logger = LoggerFactory.getLogger(NoOpOrderRequestPublisher.class);

    @Override
    public void publishPaymentRequested(PaymentRequestedEvent event) {
        logger.info("Skipping PAYMENT_REQUESTED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishPaymentRefundRequested(PaymentRefundRequestedEvent event) {
        logger.info("Skipping PAYMENT_REFUND_REQUESTED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishInventoryReservationRequested(InventoryReservationRequestedEvent event) {
        logger.info("Skipping INVENTORY_RESERVATION_REQUESTED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }
}

