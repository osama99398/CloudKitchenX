package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;

public interface OrderEventPublisher {

    void publishOrderConfirmed(OrderConfirmedEvent event);
}

