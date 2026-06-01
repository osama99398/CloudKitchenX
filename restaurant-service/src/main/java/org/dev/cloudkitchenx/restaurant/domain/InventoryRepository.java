package org.dev.cloudkitchenx.restaurant.domain;

import java.util.Optional;
import java.util.UUID;

public interface InventoryRepository {

    Optional<InventoryItem> findById(UUID inventoryItemId);

    Optional<InventoryItem> findByRestaurantIdAndMenuItemId(UUID restaurantId, UUID menuItemId);

    InventoryItem save(InventoryItem inventoryItem);
}

