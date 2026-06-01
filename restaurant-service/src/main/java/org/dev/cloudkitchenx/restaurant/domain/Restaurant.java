package org.dev.cloudkitchenx.restaurant.domain;

import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record Restaurant(
        UUID restaurantId,
        UUID ownerUserId,
        String name,
        String cuisine,
        boolean active,
        List<MenuItem> menuItems,
        Instant createdAt
) {

    public Restaurant {
        menuItems = List.copyOf(menuItems);
    }

    public Restaurant updateDetails(String name, String cuisine, boolean active) {
        return new Restaurant(restaurantId, ownerUserId, name, cuisine, active, menuItems, createdAt);
    }

    public Restaurant addMenuItem(MenuItem menuItem) {
        List<MenuItem> updatedMenuItems = new ArrayList<>(menuItems);
        updatedMenuItems.add(menuItem);
        return new Restaurant(restaurantId, ownerUserId, name, cuisine, active, updatedMenuItems, createdAt);
    }

    public Restaurant updateMenuItem(UUID menuItemId,
                                     String name,
                                     String description,
                                     BigDecimal price,
                                     boolean available) {
        List<MenuItem> updatedMenuItems = new ArrayList<>(menuItems);
        for (int index = 0; index < updatedMenuItems.size(); index++) {
            MenuItem existing = updatedMenuItems.get(index);
            if (existing.menuItemId().equals(menuItemId)) {
                updatedMenuItems.set(index, new MenuItem(menuItemId, name, description, price, available));
                return new Restaurant(restaurantId, ownerUserId, this.name, cuisine, active, updatedMenuItems, createdAt);
            }
        }
        throw new DomainException("MENU_ITEM_NOT_FOUND", "Menu item was not found for the restaurant.", HttpStatus.NOT_FOUND);
    }

    public Restaurant removeMenuItem(UUID menuItemId) {
        List<MenuItem> updatedMenuItems = new ArrayList<>(menuItems);
        boolean removed = updatedMenuItems.removeIf(menuItem -> menuItem.menuItemId().equals(menuItemId));
        if (!removed) {
            throw new DomainException("MENU_ITEM_NOT_FOUND", "Menu item was not found for the restaurant.", HttpStatus.NOT_FOUND);
        }
        return new Restaurant(restaurantId, ownerUserId, name, cuisine, active, updatedMenuItems, createdAt);
    }

    public MenuItem getMenuItem(UUID menuItemId) {
        return menuItems.stream()
                .filter(menuItem -> menuItem.menuItemId().equals(menuItemId))
                .findFirst()
                .orElseThrow(() -> new DomainException("MENU_ITEM_NOT_FOUND", "Menu item was not found for the restaurant.", HttpStatus.NOT_FOUND));
    }

    public record MenuItem(
            UUID menuItemId,
            String name,
            String description,
            BigDecimal price,
            boolean available
    ) {
    }
}

