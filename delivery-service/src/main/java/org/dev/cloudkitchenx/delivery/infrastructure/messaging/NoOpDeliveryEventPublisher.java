package org.dev.cloudkitchenx.delivery.infrastructure.messaging;

import org.dev.cloudkitchenx.delivery.application.DeliveryEventPublisher;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDispatchedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderPickedUpEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpDeliveryEventPublisher implements DeliveryEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(NoOpDeliveryEventPublisher.class);

    @Override
    public void publishAgentAssigned(DeliveryAgentAssignedEvent event) {
        logger.info("Skipping AGENT_ASSIGNED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishOrderDispatched(OrderDispatchedEvent event) {
        logger.info("Skipping ORDER_DISPATCHED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishOrderPickedUp(OrderPickedUpEvent event) {
        logger.info("Skipping ORDER_PICKED_UP publish because AWS messaging is disabled for orderId={}", event.orderId());
    }

    @Override
    public void publishOrderDelivered(OrderDeliveredEvent event) {
        logger.info("Skipping ORDER_DELIVERED publish because AWS messaging is disabled for orderId={}", event.orderId());
    }
}

