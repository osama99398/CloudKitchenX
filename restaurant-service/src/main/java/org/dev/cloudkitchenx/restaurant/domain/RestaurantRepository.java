package org.dev.cloudkitchenx.restaurant.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

public interface RestaurantRepository {

    Optional<Restaurant> findById(UUID restaurantId);

    Page<Restaurant> findAll(Pageable pageable);

    Restaurant save(Restaurant restaurant);
}

