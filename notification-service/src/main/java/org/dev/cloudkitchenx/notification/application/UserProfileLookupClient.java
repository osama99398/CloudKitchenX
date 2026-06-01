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
public class UserProfileLookupClient {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper objectMapper;
    private final NotificationDownstreamProperties downstreamProperties;

    public UserProfileLookupClient(ObjectMapper objectMapper,
                                   NotificationDownstreamProperties downstreamProperties) {
        this.objectMapper = objectMapper;
        this.downstreamProperties = downstreamProperties;
    }

    public ResolvedUserProfile getUserProfile(UUID userId) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(downstreamProperties.getUserServiceBaseUrl() + "/v1/users/" + userId))
                    .timeout(Duration.ofSeconds(5))
                    .header("X-User-Id", downstreamProperties.getInternalUserId().toString())
                    .header("X-User-Role", PlatformRole.PLATFORM_ADMIN.name())
                    .header(CorrelationContext.HEADER_NAME, CorrelationContext.current())
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new DomainException(
                        "NOTIFICATION_USER_LOOKUP_FAILED",
                        "Failed to resolve user profile for notifications.",
                        HttpStatus.SERVICE_UNAVAILABLE
                );
            }

            JsonNode data = objectMapper.readTree(response.body()).path("data");
            return new ResolvedUserProfile(
                    UUID.fromString(data.path("userId").asText()),
                    data.path("email").asText(),
                    data.path("fullName").asText(),
                    "sms:user:" + data.path("userId").asText()
            );
        } catch (IOException exception) {
            throw new DomainException(
                    "NOTIFICATION_USER_LOOKUP_FAILED",
                    "Failed to resolve user profile for notifications.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DomainException(
                    "NOTIFICATION_USER_LOOKUP_INTERRUPTED",
                    "User profile lookup was interrupted.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    public record ResolvedUserProfile(UUID userId, String email, String fullName, String smsRecipient) {
    }
}

