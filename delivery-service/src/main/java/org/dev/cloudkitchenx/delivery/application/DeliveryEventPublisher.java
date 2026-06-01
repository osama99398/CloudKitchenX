package org.dev.cloudkitchenx.delivery.application;

import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDispatchedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderPickedUpEvent;

public interface DeliveryEventPublisher {

    void publishAgentAssigned(DeliveryAgentAssignedEvent event);

    void publishOrderDispatched(OrderDispatchedEvent event);

    void publishOrderPickedUp(OrderPickedUpEvent event);

    void publishOrderDelivered(OrderDeliveredEvent event);
}

