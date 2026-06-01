package org.dev.cloudkitchenx.restaurant.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.dev.cloudkitchenx.restaurant.application.RestaurantApplicationService;
import org.dev.cloudkitchenx.restaurant.domain.Restaurant;
import org.dev.cloudkitchenx.restaurant.security.RestaurantAccessGuard;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/restaurants")
public class RestaurantController {

    private final RestaurantApplicationService restaurantApplicationService;
    private final RestaurantAccessGuard restaurantAccessGuard;

    public RestaurantController(RestaurantApplicationService restaurantApplicationService,
                                RestaurantAccessGuard restaurantAccessGuard) {
        this.restaurantApplicationService = restaurantApplicationService;
        this.restaurantAccessGuard = restaurantAccessGuard;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RestaurantResponse> createRestaurant(@Valid @RequestBody CreateRestaurantRequest request) {
        restaurantAccessGuard.assertCanCreateForOwner(request.ownerUserId());
        Restaurant restaurant = restaurantApplicationService.createRestaurant(
                request.ownerUserId(),
                request.name(),
                request.cuisine()
        );
        return ApiResponse.success(RestaurantResponse.from(restaurant));
    }

    @GetMapping("/{restaurantId}")
    public ApiResponse<RestaurantResponse> getRestaurant(@PathVariable UUID restaurantId) {
        return ApiResponse.success(RestaurantResponse.from(restaurantApplicationService.getRestaurant(restaurantId)));
    }

    @GetMapping
    public ApiResponse<RestaurantPageResponse> listRestaurants(@RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Restaurant> restaurants = restaurantApplicationService.listRestaurants(pageable);
        return ApiResponse.success(RestaurantPageResponse.from(restaurants));
    }

    @PutMapping("/{restaurantId}")
    public ApiResponse<RestaurantResponse> updateRestaurant(@PathVariable UUID restaurantId,
                                                            @Valid @RequestBody UpdateRestaurantRequest request) {
        Restaurant existing = restaurantApplicationService.getRestaurant(restaurantId);
        restaurantAccessGuard.assertCanManageRestaurant(existing.ownerUserId());
        Restaurant restaurant = restaurantApplicationService.updateRestaurant(
                restaurantId,
                request.name(),
                request.cuisine(),
                request.active()
        );
        return ApiResponse.success(RestaurantResponse.from(restaurant));
    }

    @PostMapping("/{restaurantId}/menu-items")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RestaurantResponse> addMenuItem(@PathVariable UUID restaurantId,
                                                       @Valid @RequestBody UpsertMenuItemRequest request) {
        Restaurant existing = restaurantApplicationService.getRestaurant(restaurantId);
        restaurantAccessGuard.assertCanManageRestaurant(existing.ownerUserId());
        Restaurant restaurant = restaurantApplicationService.addMenuItem(
                restaurantId,
                request.name(),
                request.description(),
                request.price(),
                request.available()
        );
        return ApiResponse.success(RestaurantResponse.from(restaurant));
    }

    @PutMapping("/{restaurantId}/menu-items/{menuItemId}")
    public ApiResponse<RestaurantResponse> updateMenuItem(@PathVariable UUID restaurantId,
                                                          @PathVariable UUID menuItemId,
                                                          @Valid @RequestBody UpsertMenuItemRequest request) {
        Restaurant existing = restaurantApplicationService.getRestaurant(restaurantId);
        restaurantAccessGuard.assertCanManageRestaurant(existing.ownerUserId());
        Restaurant restaurant = restaurantApplicationService.updateMenuItem(
                restaurantId,
                menuItemId,
                request.name(),
                request.description(),
                request.price(),
                request.available()
        );
        return ApiResponse.success(RestaurantResponse.from(restaurant));
    }

    @DeleteMapping("/{restaurantId}/menu-items/{menuItemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMenuItem(@PathVariable UUID restaurantId, @PathVariable UUID menuItemId) {
        Restaurant existing = restaurantApplicationService.getRestaurant(restaurantId);
        restaurantAccessGuard.assertCanManageRestaurant(existing.ownerUserId());
        restaurantApplicationService.deleteMenuItem(restaurantId, menuItemId);
    }

    public record CreateRestaurantRequest(
            @NotNull UUID ownerUserId,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 80) String cuisine
    ) {
    }

    public record UpdateRestaurantRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 80) String cuisine,
            boolean active
    ) {
    }

    public record UpsertMenuItemRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 240) String description,
            @NotNull @DecimalMin(value = "0.0", inclusive = false) BigDecimal price,
            boolean available
    ) {
    }

    public record RestaurantResponse(
            String restaurantId,
            String ownerUserId,
            String name,
            String cuisine,
            boolean active,
            List<MenuItemResponse> menuItems,
            String createdAt
    ) {
        private static RestaurantResponse from(Restaurant restaurant) {
            return new RestaurantResponse(
                    restaurant.restaurantId().toString(),
                    restaurant.ownerUserId().toString(),
                    restaurant.name(),
                    restaurant.cuisine(),
                    restaurant.active(),
                    restaurant.menuItems().stream().map(MenuItemResponse::from).toList(),
                    restaurant.createdAt().toString()
            );
        }
    }

    public record MenuItemResponse(
            String menuItemId,
            String name,
            String description,
            BigDecimal price,
            boolean available
    ) {
        private static MenuItemResponse from(Restaurant.MenuItem menuItem) {
            return new MenuItemResponse(
                    menuItem.menuItemId().toString(),
                    menuItem.name(),
                    menuItem.description(),
                    menuItem.price(),
                    menuItem.available()
            );
        }
    }

    public record RestaurantPageResponse(
            List<RestaurantResponse> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean first,
            boolean last
    ) {
        private static RestaurantPageResponse from(Page<Restaurant> restaurants) {
            return new RestaurantPageResponse(
                    restaurants.getContent().stream().map(RestaurantResponse::from).toList(),
                    restaurants.getNumber(),
                    restaurants.getSize(),
                    restaurants.getTotalElements(),
                    restaurants.getTotalPages(),
                    restaurants.isFirst(),
                    restaurants.isLast()
            );
        }
    }
}

