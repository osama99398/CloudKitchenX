package org.dev.cloudkitchenx.restaurant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RestaurantServiceHttpIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldManageRestaurantMenuInventoryAndListing() throws Exception {
        UUID ownerUserId = UUID.randomUUID();
        HttpHeaders ownerHeaders = forwardedHeaders(ownerUserId.toString(), "RESTAURANT_ADMIN", "restaurant-http-owner");

        ResponseEntity<String> createRestaurantResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "ownerUserId", ownerUserId,
                        "name", "Cloud Kitchen Biryani House",
                        "cuisine", "Indian"
                ), ownerHeaders),
                String.class
        );

        assertThat(createRestaurantResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode createdRestaurantBody = objectMapper.readTree(createRestaurantResponse.getBody());
        String restaurantId = createdRestaurantBody.at("/data/restaurantId").asText();
        assertThat(createdRestaurantBody.at("/data/name").asText()).isEqualTo("Cloud Kitchen Biryani House");

        ResponseEntity<String> updatedRestaurantResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId),
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "name", "Cloud Kitchen Tandoori House",
                        "cuisine", "North Indian",
                        "active", true
                ), ownerHeaders),
                String.class
        );

        assertThat(updatedRestaurantResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode updatedRestaurantBody = objectMapper.readTree(updatedRestaurantResponse.getBody());
        assertThat(updatedRestaurantBody.at("/data/cuisine").asText()).isEqualTo("North Indian");

        ResponseEntity<String> addMenuResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/menu-items"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "name", "Chicken Biryani",
                        "description", "Long grain rice with spiced chicken",
                        "price", 12.99,
                        "available", true
                ), ownerHeaders),
                String.class
        );

        assertThat(addMenuResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode addMenuBody = objectMapper.readTree(addMenuResponse.getBody());
        String menuItemId = addMenuBody.at("/data/menuItems/0/menuItemId").asText();
        assertThat(addMenuBody.at("/data/menuItems/0/name").asText()).isEqualTo("Chicken Biryani");

        ResponseEntity<String> updateMenuResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/menu-items/" + menuItemId),
                HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "name", "Chicken Biryani Deluxe",
                        "description", "Long grain rice with premium spiced chicken",
                        "price", 14.49,
                        "available", true
                ), ownerHeaders),
                String.class
        );

        assertThat(updateMenuResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode updateMenuBody = objectMapper.readTree(updateMenuResponse.getBody());
        assertThat(updateMenuBody.at("/data/menuItems/0/name").asText()).isEqualTo("Chicken Biryani Deluxe");

        ResponseEntity<String> createInventoryResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/inventory-items"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "menuItemId", menuItemId,
                        "itemName", "Chicken Biryani Deluxe",
                        "availableQuantity", 10,
                        "reorderThreshold", 2
                ), ownerHeaders),
                String.class
        );

        assertThat(createInventoryResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode inventoryBody = objectMapper.readTree(createInventoryResponse.getBody());
        String inventoryItemId = inventoryBody.at("/data/inventoryItemId").asText();

        ResponseEntity<String> adjustInventoryResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/inventory-items/" + inventoryItemId + "/adjustments"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of("quantityDelta", -3), ownerHeaders),
                String.class
        );

        assertThat(adjustInventoryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode adjustedInventoryBody = objectMapper.readTree(adjustInventoryResponse.getBody());
        assertThat(adjustedInventoryBody.at("/data/availableQuantity").asInt()).isEqualTo(7);

        ResponseEntity<String> getRestaurantResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId),
                HttpMethod.GET,
                new HttpEntity<>(ownerHeaders),
                String.class
        );

        assertThat(getRestaurantResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode fetchedRestaurantBody = objectMapper.readTree(getRestaurantResponse.getBody());
        assertThat(fetchedRestaurantBody.at("/data/menuItems/0/description").asText())
                .isEqualTo("Long grain rice with premium spiced chicken");

        ResponseEntity<String> listRestaurantsResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants?page=0&size=10"),
                HttpMethod.GET,
                new HttpEntity<>(ownerHeaders),
                String.class
        );

        assertThat(listRestaurantsResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode listBody = objectMapper.readTree(listRestaurantsResponse.getBody());
        assertThat(listBody.at("/data/content/0/restaurantId").asText()).isEqualTo(restaurantId);
        assertThat(listBody.at("/data/totalElements").asInt()).isGreaterThanOrEqualTo(1);

        ResponseEntity<Void> deleteMenuResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/menu-items/" + menuItemId),
                HttpMethod.DELETE,
                new HttpEntity<>(ownerHeaders),
                Void.class
        );

        assertThat(deleteMenuResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> restaurantAfterDeleteResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId),
                HttpMethod.GET,
                new HttpEntity<>(ownerHeaders),
                String.class
        );
        JsonNode restaurantAfterDeleteBody = objectMapper.readTree(restaurantAfterDeleteResponse.getBody());
        assertThat(restaurantAfterDeleteBody.at("/data/menuItems").isEmpty()).isTrue();
    }

    @Test
    void shouldRejectMutationsForDifferentOwner() {
        UUID ownerUserId = UUID.randomUUID();
        HttpHeaders attackerHeaders = forwardedHeaders(UUID.randomUUID().toString(), "RESTAURANT_ADMIN", "restaurant-http-attacker");

        ResponseEntity<String> createRestaurantResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "ownerUserId", ownerUserId,
                        "name", "Forbidden Kitchen",
                        "cuisine", "Fusion"
                ), attackerHeaders),
                String.class
        );

        assertThat(createRestaurantResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private HttpHeaders forwardedHeaders(String userId, String role, String correlationId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", userId);
        headers.set("X-User-Role", role);
        headers.set("X-Correlation-Id", correlationId);
        return headers;
    }

    private String baseUrl(String path) {
        return "http://localhost:" + port + path;
    }
}

