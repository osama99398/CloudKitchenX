package org.dev.cloudkitchenx.restaurant.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataInventoryRepository extends JpaRepository<InventoryItemEntity, UUID> {

    Optional<InventoryItemEntity> findByRestaurantIdAndMenuItemId(UUID restaurantId, UUID menuItemId);
}

