package org.dev.cloudkitchenx.restaurant.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SpringDataRestaurantRepository extends JpaRepository<RestaurantEntity, UUID> {
}

