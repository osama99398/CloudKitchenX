package org.dev.cloudkitchenx.restaurant.application;

import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationFailedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.MenuUpdatedEvent;

public interface RestaurantEventPublisher {

    void publishMenuUpdated(MenuUpdatedEvent event);

    void publishInventoryReserved(InventoryReservedEvent event);

    void publishInventoryReservationFailed(InventoryReservationFailedEvent event);
}

