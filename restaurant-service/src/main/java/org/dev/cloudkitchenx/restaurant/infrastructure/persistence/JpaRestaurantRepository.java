package org.dev.cloudkitchenx.restaurant.infrastructure.persistence;

import org.dev.cloudkitchenx.restaurant.domain.Restaurant;
import org.dev.cloudkitchenx.restaurant.domain.RestaurantRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaRestaurantRepository implements RestaurantRepository {

    private final SpringDataRestaurantRepository springDataRepo;

    public JpaRestaurantRepository(SpringDataRestaurantRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public Optional<Restaurant> findById(UUID restaurantId) {
        return springDataRepo.findById(restaurantId).map(this::toDomain);
    }

    @Override
    public Page<Restaurant> findAll(Pageable pageable) {
        return springDataRepo.findAll(pageable).map(this::toDomain);
    }

    @Override
    public Restaurant save(Restaurant restaurant) {
        RestaurantEntity entity = springDataRepo.findById(restaurant.restaurantId())
                .orElse(new RestaurantEntity());
        entity.setRestaurantId(restaurant.restaurantId());
        entity.setOwnerUserId(restaurant.ownerUserId());
        entity.setName(restaurant.name());
        entity.setCuisine(restaurant.cuisine());
        entity.setActive(restaurant.active());
        entity.setCreatedAt(restaurant.createdAt());

        entity.getMenuItems().clear();
        restaurant.menuItems().forEach(menuItem -> {
            MenuItemEmbeddable embeddable = new MenuItemEmbeddable();
            embeddable.setMenuItemId(menuItem.menuItemId());
            embeddable.setName(menuItem.name());
            embeddable.setDescription(menuItem.description());
            embeddable.setPrice(menuItem.price());
            embeddable.setAvailable(menuItem.available());
            entity.getMenuItems().add(embeddable);
        });

        return toDomain(springDataRepo.save(entity));
    }

    private Restaurant toDomain(RestaurantEntity entity) {
        List<Restaurant.MenuItem> menuItems = entity.getMenuItems().stream()
                .map(menuItem -> new Restaurant.MenuItem(
                        menuItem.getMenuItemId(),
                        menuItem.getName(),
                        menuItem.getDescription(),
                        menuItem.getPrice(),
                        menuItem.isAvailable()
                ))
                .toList();

        return new Restaurant(
                entity.getRestaurantId(),
                entity.getOwnerUserId(),
                entity.getName(),
                entity.getCuisine(),
                entity.isActive(),
                menuItems,
                entity.getCreatedAt()
        );
    }
}

