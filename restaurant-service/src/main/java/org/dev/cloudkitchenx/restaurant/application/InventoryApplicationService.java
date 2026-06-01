package org.dev.cloudkitchenx.restaurant.application;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.dev.cloudkitchenx.restaurant.domain.InventoryItem;
import org.dev.cloudkitchenx.restaurant.domain.InventoryRepository;
import org.dev.cloudkitchenx.restaurant.domain.Restaurant;
import org.dev.cloudkitchenx.restaurant.domain.RestaurantRepository;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationFailedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservedEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class InventoryApplicationService {

    private final InventoryRepository inventoryRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantEventPublisher restaurantEventPublisher;

    public InventoryApplicationService(InventoryRepository inventoryRepository,
                                       RestaurantRepository restaurantRepository,
                                       RestaurantEventPublisher restaurantEventPublisher) {
        this.inventoryRepository = inventoryRepository;
        this.restaurantRepository = restaurantRepository;
        this.restaurantEventPublisher = restaurantEventPublisher;
    }

    @Transactional
    public InventoryItem createInventoryItem(UUID restaurantId,
                                             UUID menuItemId,
                                             String itemName,
                                             int availableQuantity,
                                             int reorderThreshold) {
        Restaurant restaurant = getRestaurant(restaurantId);
        validateMenuItemExists(restaurant, menuItemId);
        inventoryRepository.findByRestaurantIdAndMenuItemId(restaurantId, menuItemId).ifPresent(existing -> {
            throw new DomainException("INVENTORY_ALREADY_EXISTS", "Inventory already exists for this menu item.", HttpStatus.CONFLICT);
        });

        InventoryItem inventoryItem = new InventoryItem(
                UUID.randomUUID(),
                restaurantId,
                menuItemId,
                itemName,
                availableQuantity,
                reorderThreshold,
                0,
                Instant.now(),
                Instant.now()
        );
        return inventoryRepository.save(inventoryItem);
    }

    @Transactional
    public InventoryItem adjustInventory(UUID restaurantId, UUID inventoryItemId, int quantityDelta) {
        InventoryItem inventoryItem = getInventoryItem(inventoryItemId);
        verifyRestaurantOwnership(restaurantId, inventoryItem);
        int updatedQuantity = inventoryItem.availableQuantity() + quantityDelta;
        if (updatedQuantity < 0) {
            throw new DomainException("INVENTORY_NEGATIVE_STOCK", "Inventory adjustment would result in negative stock.", HttpStatus.CONFLICT);
        }
        return inventoryRepository.save(inventoryItem.adjustQuantity(quantityDelta));
    }

    @Transactional(readOnly = true)
    public InventoryItem getInventoryItem(UUID inventoryItemId) {
        return inventoryRepository.findById(inventoryItemId)
                .orElseThrow(() -> new DomainException("INVENTORY_ITEM_NOT_FOUND", "Inventory item was not found.", HttpStatus.NOT_FOUND));
    }

    @CircuitBreaker(name = "inventory-service", fallbackMethod = "inventoryFallback")
    @Transactional(noRollbackFor = DomainException.class)
    public List<InventoryItem> reserveInventory(UUID restaurantId, List<InventoryReservationRequest> reservationRequests) {
        return reserveInventory(null, restaurantId, reservationRequests);
    }

    @CircuitBreaker(name = "inventory-service", fallbackMethod = "inventoryFallbackWithOrderId")
    @Transactional(noRollbackFor = DomainException.class)
    public List<InventoryItem> reserveInventory(UUID orderId,
                                                UUID restaurantId,
                                                List<InventoryReservationRequest> reservationRequests) {
        return reservationRequests.stream().map(request -> reserveSingle(orderId, restaurantId, request)).toList();
    }

    @SuppressWarnings("unused")
    private List<InventoryItem> inventoryFallback(UUID restaurantId,
                                                  List<InventoryReservationRequest> reservationRequests,
                                                  Throwable throwable) {
        if (throwable instanceof CallNotPermittedException) {
            throw new DomainException(
                    "INVENTORY_SERVICE_UNAVAILABLE",
                    "Inventory reservation is temporarily unavailable because the circuit breaker is open.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
        if (throwable instanceof DomainException domainException) {
            throw domainException;
        }
        throw new DomainException(
                "INVENTORY_RESERVATION_FAILED",
                "Inventory reservation failed due to an unexpected downstream error.",
                HttpStatus.SERVICE_UNAVAILABLE
        );
    }

    @SuppressWarnings("unused")
    private List<InventoryItem> inventoryFallbackWithOrderId(UUID orderId,
                                                             UUID restaurantId,
                                                             List<InventoryReservationRequest> reservationRequests,
                                                             Throwable throwable) {
        return inventoryFallback(restaurantId, reservationRequests, throwable);
    }

    private InventoryItem reserveSingle(UUID orderId, UUID restaurantId, InventoryReservationRequest request) {
        InventoryItem inventoryItem = inventoryRepository.findByRestaurantIdAndMenuItemId(restaurantId, request.menuItemId())
                .orElseThrow(() -> publishFailureAndThrow(
                        orderId,
                        restaurantId,
                        request.menuItemId(),
                        request.quantity(),
                        "INVENTORY_ITEM_NOT_FOUND",
                        "Inventory for the requested menu item was not found.",
                        HttpStatus.NOT_FOUND
                ));

        if (inventoryItem.availableQuantity() < request.quantity()) {
            throw publishFailureAndThrow(
                    orderId,
                    restaurantId,
                    request.menuItemId(),
                    request.quantity(),
                    "INVENTORY_INSUFFICIENT_STOCK",
                    "Insufficient stock for menu item " + request.menuItemId() + ".",
                    HttpStatus.CONFLICT
            );
        }

        InventoryItem reserved = inventoryRepository.save(inventoryItem.reserve(request.quantity()));
        restaurantEventPublisher.publishInventoryReserved(new InventoryReservedEvent(
                orderId,
                reserved.restaurantId(),
                reserved.inventoryItemId(),
                reserved.menuItemId(),
                request.quantity(),
                reserved.availableQuantity(),
                Instant.now(),
                CorrelationContext.current()
        ));
        return reserved;
    }

    private DomainException publishFailureAndThrow(UUID orderId,
                                                   UUID restaurantId,
                                                   UUID menuItemId,
                                                   int requestedQuantity,
                                                   String reasonCode,
                                                   String message,
                                                   HttpStatus httpStatus) {
        restaurantEventPublisher.publishInventoryReservationFailed(new InventoryReservationFailedEvent(
                orderId,
                restaurantId,
                menuItemId,
                requestedQuantity,
                reasonCode,
                Instant.now(),
                CorrelationContext.current()
        ));
        return new DomainException(reasonCode, message, httpStatus);
    }

    private Restaurant getRestaurant(UUID restaurantId) {
        return restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new DomainException("RESTAURANT_NOT_FOUND", "Restaurant was not found.", HttpStatus.NOT_FOUND));
    }

    private void validateMenuItemExists(Restaurant restaurant, UUID menuItemId) {
        restaurant.getMenuItem(menuItemId);
    }

    private void verifyRestaurantOwnership(UUID restaurantId, InventoryItem inventoryItem) {
        if (!inventoryItem.restaurantId().equals(restaurantId)) {
            throw new DomainException(
                    "INVENTORY_RESTAURANT_MISMATCH",
                    "Inventory item does not belong to the provided restaurant.",
                    HttpStatus.BAD_REQUEST
            );
        }
    }

    public record InventoryReservationRequest(UUID menuItemId, int quantity) {
    }
}

