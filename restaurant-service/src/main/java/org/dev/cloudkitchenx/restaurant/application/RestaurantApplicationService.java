package org.dev.cloudkitchenx.restaurant.application;

import org.dev.cloudkitchenx.restaurant.domain.Restaurant;
import org.dev.cloudkitchenx.restaurant.domain.RestaurantRepository;
import org.dev.cloudkitchenx.shared.events.restaurant.MenuUpdatedEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class RestaurantApplicationService {

    public static final String RESTAURANTS_CACHE = "restaurants";

    private final RestaurantRepository restaurantRepository;
    private final RestaurantEventPublisher restaurantEventPublisher;

    public RestaurantApplicationService(RestaurantRepository restaurantRepository,
                                        RestaurantEventPublisher restaurantEventPublisher) {
        this.restaurantRepository = restaurantRepository;
        this.restaurantEventPublisher = restaurantEventPublisher;
    }

    @Transactional
    public Restaurant createRestaurant(UUID ownerUserId, String name, String cuisine) {
        Restaurant restaurant = new Restaurant(
                UUID.randomUUID(),
                ownerUserId,
                name,
                cuisine,
                true,
                List.of(),
                Instant.now()
        );
        return restaurantRepository.save(restaurant);
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = RESTAURANTS_CACHE, key = "#restaurantId")
    public Restaurant getRestaurant(UUID restaurantId) {
        return restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new DomainException("RESTAURANT_NOT_FOUND", "Restaurant was not found.", HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public Page<Restaurant> listRestaurants(Pageable pageable) {
        return restaurantRepository.findAll(pageable);
    }

    @Transactional
    @CachePut(cacheNames = RESTAURANTS_CACHE, key = "#restaurantId")
    public Restaurant updateRestaurant(UUID restaurantId, String name, String cuisine, boolean active) {
        Restaurant updatedRestaurant = getRestaurant(restaurantId).updateDetails(name, cuisine, active);
        return restaurantRepository.save(updatedRestaurant);
    }

    @Transactional
    @CachePut(cacheNames = RESTAURANTS_CACHE, key = "#restaurantId")
    public Restaurant addMenuItem(UUID restaurantId,
                                  String name,
                                  String description,
                                  BigDecimal price,
                                  boolean available) {
        Restaurant updatedRestaurant = getRestaurant(restaurantId).addMenuItem(
                new Restaurant.MenuItem(UUID.randomUUID(), name, description, price, available)
        );
        Restaurant savedRestaurant = restaurantRepository.save(updatedRestaurant);
        Restaurant.MenuItem menuItem = savedRestaurant.menuItems().get(savedRestaurant.menuItems().size() - 1);
        publishMenuUpdated(savedRestaurant.restaurantId(), menuItem.menuItemId(), "ADDED");
        return savedRestaurant;
    }

    @Transactional
    @CachePut(cacheNames = RESTAURANTS_CACHE, key = "#restaurantId")
    public Restaurant updateMenuItem(UUID restaurantId,
                                     UUID menuItemId,
                                     String name,
                                     String description,
                                     BigDecimal price,
                                     boolean available) {
        Restaurant savedRestaurant = restaurantRepository.save(
                getRestaurant(restaurantId).updateMenuItem(menuItemId, name, description, price, available)
        );
        publishMenuUpdated(savedRestaurant.restaurantId(), menuItemId, "UPDATED");
        return savedRestaurant;
    }

    @Transactional
    @CacheEvict(cacheNames = RESTAURANTS_CACHE, key = "#restaurantId")
    public void deleteMenuItem(UUID restaurantId, UUID menuItemId) {
        restaurantRepository.save(getRestaurant(restaurantId).removeMenuItem(menuItemId));
        publishMenuUpdated(restaurantId, menuItemId, "DELETED");
    }

    private void publishMenuUpdated(UUID restaurantId, UUID menuItemId, String changeType) {
        restaurantEventPublisher.publishMenuUpdated(new MenuUpdatedEvent(
                restaurantId,
                menuItemId,
                changeType,
                Instant.now(),
                CorrelationContext.current()
        ));
    }
}

