package org.dev.cloudkitchenx.restaurant.infrastructure.persistence;

import org.dev.cloudkitchenx.restaurant.domain.InventoryItem;
import org.dev.cloudkitchenx.restaurant.domain.InventoryRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaInventoryRepository implements InventoryRepository {

    private final SpringDataInventoryRepository springDataInventoryRepository;

    public JpaInventoryRepository(SpringDataInventoryRepository springDataInventoryRepository) {
        this.springDataInventoryRepository = springDataInventoryRepository;
    }

    @Override
    public Optional<InventoryItem> findById(UUID inventoryItemId) {
        return springDataInventoryRepository.findById(inventoryItemId).map(this::toDomain);
    }

    @Override
    public Optional<InventoryItem> findByRestaurantIdAndMenuItemId(UUID restaurantId, UUID menuItemId) {
        return springDataInventoryRepository.findByRestaurantIdAndMenuItemId(restaurantId, menuItemId).map(this::toDomain);
    }

    @Override
    public InventoryItem save(InventoryItem inventoryItem) {
        InventoryItemEntity entity = springDataInventoryRepository.findById(inventoryItem.inventoryItemId())
                .orElse(new InventoryItemEntity());
        entity.setInventoryItemId(inventoryItem.inventoryItemId());
        entity.setRestaurantId(inventoryItem.restaurantId());
        entity.setMenuItemId(inventoryItem.menuItemId());
        entity.setItemName(inventoryItem.itemName());
        entity.setAvailableQuantity(inventoryItem.availableQuantity());
        entity.setReorderThreshold(inventoryItem.reorderThreshold());
        entity.setCreatedAt(inventoryItem.createdAt());
        entity.setUpdatedAt(inventoryItem.updatedAt());
        return toDomain(springDataInventoryRepository.save(entity));
    }

    private InventoryItem toDomain(InventoryItemEntity entity) {
        return new InventoryItem(
                entity.getInventoryItemId(),
                entity.getRestaurantId(),
                entity.getMenuItemId(),
                entity.getItemName(),
                entity.getAvailableQuantity(),
                entity.getReorderThreshold(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}

