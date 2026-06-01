package org.dev.cloudkitchenx.order.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.config.RestaurantServiceProperties;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
public class RestaurantCatalogClient {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final RestaurantServiceProperties restaurantServiceProperties;

    public RestaurantCatalogClient(HttpClient restaurantServiceHttpClient,
                                   ObjectMapper objectMapper,
                                   RestaurantServiceProperties restaurantServiceProperties) {
        this.httpClient = restaurantServiceHttpClient;
        this.objectMapper = objectMapper;
        this.restaurantServiceProperties = restaurantServiceProperties;
    }

    public ResolvedRestaurant getRestaurant(UUID restaurantId) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(restaurantServiceProperties.getBaseUrl() + "/v1/restaurants/" + restaurantId))
                    .timeout(Duration.ofSeconds(5))
                    .header(CorrelationContext.HEADER_NAME, CorrelationContext.current())
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                throw new DomainException("RESTAURANT_NOT_FOUND", "Restaurant was not found.", HttpStatus.NOT_FOUND);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new DomainException("RESTAURANT_LOOKUP_FAILED", "Failed to resolve restaurant from restaurant-service.", HttpStatus.SERVICE_UNAVAILABLE);
            }
            JsonNode restaurant = objectMapper.readTree(response.body()).path("data");
            List<PlacedOrder.OrderLine> orderLines = java.util.stream.StreamSupport.stream(restaurant.path("menuItems").spliterator(), false)
                    .map(node -> new ResolvedMenuItem(
                            UUID.fromString(node.path("menuItemId").asText()),
                            node.path("name").asText(),
                            node.path("description").asText(),
                            node.path("price").decimalValue(),
                            node.path("available").asBoolean()
                    ))
                    .map(menuItem -> new PlacedOrder.OrderLine(menuItem.menuItemId(), menuItem.name(), 0, menuItem.price(), BigDecimal.ZERO))
                    .toList();
            return new ResolvedRestaurant(
                    UUID.fromString(restaurant.path("restaurantId").asText()),
                    orderLines.stream().map(line -> new ResolvedMenuItem(line.menuItemId(), line.itemName(), "", line.unitPrice(), true)).toList(),
                    restaurant.path("active").asBoolean(true)
            );
        } catch (IOException | InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DomainException("RESTAURANT_LOOKUP_FAILED", "Failed to resolve restaurant from restaurant-service.", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public record ResolvedRestaurant(UUID restaurantId, List<ResolvedMenuItem> menuItems, boolean active) {
    }

    public record ResolvedMenuItem(UUID menuItemId, String name, String description, BigDecimal price, boolean available) {
    }
}

