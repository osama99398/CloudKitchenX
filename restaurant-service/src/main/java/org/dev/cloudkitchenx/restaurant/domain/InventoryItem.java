package org.dev.cloudkitchenx.restaurant.domain;

import java.time.Instant;
import java.util.UUID;

public record InventoryItem(
        UUID inventoryItemId,
        UUID restaurantId,
        UUID menuItemId,
        String itemName,
        int availableQuantity,
        int reorderThreshold,
        long version,
        Instant createdAt,
        Instant updatedAt
) {

    public InventoryItem adjustQuantity(int quantityDelta) {
        return new InventoryItem(
                inventoryItemId,
                restaurantId,
                menuItemId,
                itemName,
                availableQuantity + quantityDelta,
                reorderThreshold,
                version,
                createdAt,
                Instant.now()
        );
    }

    public InventoryItem reserve(int quantity) {
        return new InventoryItem(
                inventoryItemId,
                restaurantId,
                menuItemId,
                itemName,
                availableQuantity - quantity,
                reorderThreshold,
                version,
                createdAt,
                Instant.now()
        );
    }

    public boolean isBelowReorderThreshold() {
        return availableQuantity <= reorderThreshold;
    }
}

