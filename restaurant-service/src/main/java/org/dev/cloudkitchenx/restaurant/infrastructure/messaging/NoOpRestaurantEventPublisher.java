package org.dev.cloudkitchenx.restaurant.infrastructure.messaging;

import org.dev.cloudkitchenx.restaurant.application.RestaurantEventPublisher;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationFailedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.MenuUpdatedEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpRestaurantEventPublisher implements RestaurantEventPublisher {

    @Override
    public void publishMenuUpdated(MenuUpdatedEvent event) {
    }

    @Override
    public void publishInventoryReserved(InventoryReservedEvent event) {
    }

    @Override
    public void publishInventoryReservationFailed(InventoryReservationFailedEvent event) {
    }
}

