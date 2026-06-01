package org.dev.cloudkitchenx.restaurant.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.dev.cloudkitchenx.restaurant.application.InventoryApplicationService;
import org.dev.cloudkitchenx.restaurant.application.RestaurantApplicationService;
import org.dev.cloudkitchenx.restaurant.domain.InventoryItem;
import org.dev.cloudkitchenx.restaurant.domain.Restaurant;
import org.dev.cloudkitchenx.restaurant.security.RestaurantAccessGuard;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/v1/restaurants/{restaurantId}/inventory-items")
public class InventoryController {

    private final InventoryApplicationService inventoryApplicationService;
    private final RestaurantApplicationService restaurantApplicationService;
    private final RestaurantAccessGuard restaurantAccessGuard;

    public InventoryController(InventoryApplicationService inventoryApplicationService,
                               RestaurantApplicationService restaurantApplicationService,
                               RestaurantAccessGuard restaurantAccessGuard) {
        this.inventoryApplicationService = inventoryApplicationService;
        this.restaurantApplicationService = restaurantApplicationService;
        this.restaurantAccessGuard = restaurantAccessGuard;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InventoryItemResponse> createInventoryItem(@PathVariable UUID restaurantId,
                                                                  @Valid @RequestBody CreateInventoryItemRequest request) {
        Restaurant restaurant = restaurantApplicationService.getRestaurant(restaurantId);
        restaurantAccessGuard.assertCanManageRestaurant(restaurant.ownerUserId());
        InventoryItem inventoryItem = inventoryApplicationService.createInventoryItem(
                restaurantId,
                request.menuItemId(),
                request.itemName(),
                request.availableQuantity(),
                request.reorderThreshold()
        );
        return ApiResponse.success(InventoryItemResponse.from(inventoryItem));
    }

    @PostMapping("/{inventoryItemId}/adjustments")
    public ApiResponse<InventoryItemResponse> adjustInventory(@PathVariable UUID restaurantId,
                                                              @PathVariable UUID inventoryItemId,
                                                              @Valid @RequestBody AdjustInventoryRequest request) {
        Restaurant restaurant = restaurantApplicationService.getRestaurant(restaurantId);
        restaurantAccessGuard.assertCanManageRestaurant(restaurant.ownerUserId());
        InventoryItem inventoryItem = inventoryApplicationService.adjustInventory(
                restaurantId,
                inventoryItemId,
                request.quantityDelta()
        );
        return ApiResponse.success(InventoryItemResponse.from(inventoryItem));
    }

    @GetMapping("/{inventoryItemId}")
    public ApiResponse<InventoryItemResponse> getInventoryItem(@PathVariable UUID inventoryItemId) {
        return ApiResponse.success(InventoryItemResponse.from(inventoryApplicationService.getInventoryItem(inventoryItemId)));
    }

    public record CreateInventoryItemRequest(
            @NotNull UUID menuItemId,
            @NotBlank @Size(max = 120) String itemName,
            @Min(0) int availableQuantity,
            @Min(0) int reorderThreshold
    ) {
    }

    public record AdjustInventoryRequest(
            @NotNull
            @Min(value = -100000, message = "quantityDelta must be >= -100000")
            @Max(value = 100000, message = "quantityDelta must be <= 100000")
            Integer quantityDelta
    ) {
    }

    public record InventoryItemResponse(
            String inventoryItemId,
            String restaurantId,
            String menuItemId,
            String itemName,
            int availableQuantity,
            int reorderThreshold,
            long version,
            boolean belowReorderThreshold,
            String createdAt,
            String updatedAt
    ) {
        private static InventoryItemResponse from(InventoryItem inventoryItem) {
            return new InventoryItemResponse(
                    inventoryItem.inventoryItemId().toString(),
                    inventoryItem.restaurantId().toString(),
                    inventoryItem.menuItemId().toString(),
                    inventoryItem.itemName(),
                    inventoryItem.availableQuantity(),
                    inventoryItem.reorderThreshold(),
                    inventoryItem.version(),
                    inventoryItem.isBelowReorderThreshold(),
                    inventoryItem.createdAt().toString(),
                    inventoryItem.updatedAt().toString()
            );
        }
    }
}

