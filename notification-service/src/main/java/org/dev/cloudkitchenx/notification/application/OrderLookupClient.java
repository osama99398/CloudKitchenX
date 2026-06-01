package org.dev.cloudkitchenx.notification.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.notification.config.NotificationDownstreamProperties;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

@Component
public class OrderLookupClient {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper objectMapper;
    private final NotificationDownstreamProperties downstreamProperties;

    public OrderLookupClient(ObjectMapper objectMapper,
                             NotificationDownstreamProperties downstreamProperties) {
        this.objectMapper = objectMapper;
        this.downstreamProperties = downstreamProperties;
    }

    public UUID getCustomerUserId(UUID orderId) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(downstreamProperties.getOrderServiceBaseUrl() + "/v1/orders/" + orderId))
                    .timeout(Duration.ofSeconds(5))
                    .header("X-User-Id", downstreamProperties.getInternalUserId().toString())
                    .header("X-User-Role", PlatformRole.PLATFORM_ADMIN.name())
                    .header(CorrelationContext.HEADER_NAME, CorrelationContext.current())
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new DomainException(
                        "NOTIFICATION_ORDER_LOOKUP_FAILED",
                        "Failed to resolve order owner for notifications.",
                        HttpStatus.SERVICE_UNAVAILABLE
                );
            }

            JsonNode data = objectMapper.readTree(response.body()).path("data");
            return UUID.fromString(data.path("customerUserId").asText());
        } catch (IOException exception) {
            throw new DomainException(
                    "NOTIFICATION_ORDER_LOOKUP_FAILED",
                    "Failed to resolve order owner for notifications.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DomainException(
                    "NOTIFICATION_ORDER_LOOKUP_INTERRUPTED",
                    "Order lookup was interrupted.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }
}

