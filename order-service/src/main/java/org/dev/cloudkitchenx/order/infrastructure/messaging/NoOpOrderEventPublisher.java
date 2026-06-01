package org.dev.cloudkitchenx.order.infrastructure.messaging;

import org.dev.cloudkitchenx.order.application.OrderEventPublisher;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpOrderEventPublisher implements OrderEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(NoOpOrderEventPublisher.class);

    @Override
    public void publishOrderConfirmed(OrderConfirmedEvent event) {
        logger.info("Skipping ORDER_CONFIRMED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }
}

