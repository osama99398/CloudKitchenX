package org.dev.cloudkitchenx.gateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import redis.embedded.RedisServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.net.ServerSocket;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class ApiGatewayRoutingIntegrationTest {

    private static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String TOKEN_PREFIX = "valid-token-";
    private static final String VALID_USER_ID = "2eaa0f8d-71c4-4a34-9af6-7efcfe8f5839";
    private static final String USER_ROUTE_USER_ID = "de3eef31-3e6b-4a7c-8ea3-cdc1bc70a5f6";
    private static final String RESTAURANT_ROUTE_USER_ID = "9bcb72f0-9b40-453e-9a8a-dac4816f9c13";
    private static final String ORDER_ROUTE_USER_ID = "19d6de58-f0cc-42a5-aeb1-a63aa830ea9b";
    private static final String PAYMENT_ROUTE_USER_ID = "534f3430-54da-42b4-8190-78f2ef271f98";
    private static final String DELIVERY_ROUTE_USER_ID = "0cf54f79-fb6e-4204-a49f-af173d2eaa61";
    private static final String NOTIFICATION_ROUTE_USER_ID = "236b214f-17fd-4cb4-8b94-4f36cb40656f";
    private static final String DEFAULT_LIMIT_USER_ID = "8fdcf440-eb03-43f2-b0fd-1bd8f6e86a21";
    private static final String ORDER_LIMIT_USER_ID = "7446ea44-e0a0-48d4-b7f8-f9ef2cdb649a";
    private static final String VALID_ROLE = "CUSTOMER";

    private static HttpServer backend;
    private static RedisServer redis;
    private static int redisPort;
    private static final AtomicInteger validateRequestCount = new AtomicInteger();

    @Autowired
    private WebTestClient webTestClient;

    @BeforeAll
    static void startInfrastructure() throws IOException {
        ensureInfrastructureStarted();
    }

    @AfterAll
    static void stopInfrastructure() {
        if (backend != null) {
            backend.stop(0);
        }
        if (redis != null) {
            redis.stop();
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) throws IOException {
        ensureInfrastructureStarted();
        registry.add(
                "cloudkitchenx.gateway.identity-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.protected-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.user-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.restaurant-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.order-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.payment-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.delivery-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add(
                "cloudkitchenx.gateway.notification-base-url",
                () -> "http://localhost:" + backend.getAddress().getPort()
        );
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> redisPort);
        registry.add("cloudkitchenx.gateway.rate-limits.auth.requests-per-minute", () -> 2);
        registry.add("cloudkitchenx.gateway.rate-limits.orders.requests-per-minute", () -> 2);
        registry.add("cloudkitchenx.gateway.rate-limits.default-rule.requests-per-minute", () -> 2);
    }

    private static void ensureInfrastructureStarted() throws IOException {
        ensureRedisStarted();
        ensureBackendStarted();
    }

    private static void ensureRedisStarted() {
        if (redis != null) {
            return;
        }
        redisPort = findAvailablePort();
        redis = new RedisServer(redisPort);
        redis.start();
    }

    private static int findAvailablePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to allocate a Redis test port", exception);
        }
    }

    private static void ensureBackendStarted() throws IOException {
        if (backend != null) {
            return;
        }
        backend = HttpServer.create(new InetSocketAddress(0), 0);
        backend.createContext("/", new EchoHandler());
        backend.start();
    }

    @Test
    void shouldBypassJwtValidationForPublicAuthRoutes() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.post()
                .uri("/api/v1/auth/login")
                .header("X-Forwarded-For", "198.51.100.10")
                .header("Content-Type", "application/json")
                .bodyValue("{\"email\":\"demo@example.com\",\"password\":\"Password123!\"}")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/auth/login\"");
        assertThat(responseBody).contains("\"correlationId\":\"");
        assertThat(validateRequestCount.get()).isZero();
    }

    @Test
    void shouldReturn401WhenProtectedRouteIsMissingBearerToken() {
        validateRequestCount.set(0);

        webTestClient.get()
                .uri("/api/test/protected/profile")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().exists("X-Correlation-Id")
                .expectBody()
                .jsonPath("$.code").isEqualTo("GATEWAY_AUTHORIZATION_HEADER_INVALID")
                .jsonPath("$.path").isEqualTo("/api/test/protected/profile");

        assertThat(validateRequestCount.get()).isZero();
    }

    @Test
    void shouldReturn401WhenBearerTokenIsInvalid() {
        validateRequestCount.set(0);

        webTestClient.get()
                .uri("/api/test/protected/profile")
                .header("Authorization", "Bearer invalid-token")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().exists("X-Correlation-Id")
                .expectBody()
                .jsonPath("$.code").isEqualTo("GATEWAY_JWT_INVALID")
                .jsonPath("$.path").isEqualTo("/api/test/protected/profile");

        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldForwardTrustedIdentityHeadersForValidBearerToken() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/test/protected/profile")
                .header("Authorization", bearerToken(VALID_USER_ID))
                .header("X-User-Id", "spoofed-user")
                .header("X-User-Role", "SPOOFED_ROLE")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/protected/profile\"");
        assertThat(responseBody).contains("\"userId\":\"" + VALID_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(responseBody).doesNotContain("spoofed-user");
        assertThat(responseBody).doesNotContain("SPOOFED_ROLE");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldRouteUserRequestsToUserServiceAndForwardTrustedIdentityHeaders() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/v1/users/" + USER_ROUTE_USER_ID)
                .header("Authorization", bearerToken(USER_ROUTE_USER_ID))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/users/" + USER_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"userId\":\"" + USER_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldRouteRestaurantRequestsToRestaurantServiceAndForwardTrustedIdentityHeaders() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/v1/restaurants/9b8d1b71-66e3-4b0e-8775-cda3e265c3df")
                .header("Authorization", bearerToken(RESTAURANT_ROUTE_USER_ID))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/restaurants/9b8d1b71-66e3-4b0e-8775-cda3e265c3df\"");
        assertThat(responseBody).contains("\"userId\":\"" + RESTAURANT_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldRouteOrderRequestsToOrderServiceAndForwardTrustedIdentityHeaders() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/v1/orders/0d5b5b73-bafb-4502-91cd-f2f589a83ee5")
                .header("Authorization", bearerToken(ORDER_ROUTE_USER_ID))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/orders/0d5b5b73-bafb-4502-91cd-f2f589a83ee5\"");
        assertThat(responseBody).contains("\"userId\":\"" + ORDER_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldRoutePaymentRequestsToPaymentServiceAndForwardTrustedIdentityHeaders() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/v1/payments/orders/5d0a31cc-4e74-41a9-b8f5-1a3ec08a02b9")
                .header("Authorization", bearerToken(PAYMENT_ROUTE_USER_ID))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/payments/orders/5d0a31cc-4e74-41a9-b8f5-1a3ec08a02b9\"");
        assertThat(responseBody).contains("\"userId\":\"" + PAYMENT_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldRouteDeliveryRequestsToDeliveryServiceAndForwardTrustedIdentityHeaders() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/v1/deliveries/55acc266-c1d1-4f7a-9e5d-55ef4f21dfaa")
                .header("Authorization", bearerToken(DELIVERY_ROUTE_USER_ID))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/deliveries/55acc266-c1d1-4f7a-9e5d-55ef4f21dfaa\"");
        assertThat(responseBody).contains("\"userId\":\"" + DELIVERY_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldRouteNotificationRequestsToNotificationServiceAndForwardTrustedIdentityHeaders() {
        validateRequestCount.set(0);

        String responseBody = webTestClient.get()
                .uri("/api/v1/notifications/users/" + NOTIFICATION_ROUTE_USER_ID)
                .header("Authorization", bearerToken(NOTIFICATION_ROUTE_USER_ID))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1")
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"path\":\"/v1/notifications/users/" + NOTIFICATION_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"userId\":\"" + NOTIFICATION_ROUTE_USER_ID + "\"");
        assertThat(responseBody).contains("\"role\":\"" + VALID_ROLE + "\"");
        assertThat(validateRequestCount.get()).isEqualTo(1);
    }

    @Test
    void shouldPreserveIncomingCorrelationIdAcrossGatewayAndDownstream() {
        validateRequestCount.set(0);
        String correlationId = "corr-gateway-downstream-test";

        String responseBody = webTestClient.get()
                .uri("/api/test/protected/profile")
                .header("Authorization", bearerToken(VALID_USER_ID))
                .header(CORRELATION_HEADER, correlationId)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(CORRELATION_HEADER, correlationId)
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(responseBody).contains("\"correlationId\":\"" + correlationId + "\"");
    }

    @Test
    void shouldRateLimitPublicAuthRoutesPerIp() {
        validateRequestCount.set(0);

        for (int index = 0; index < 2; index++) {
            webTestClient.post()
                    .uri("/api/v1/auth/login")
                    .header("X-Forwarded-For", "198.51.100.20")
                    .header("Content-Type", "application/json")
                    .bodyValue("{\"email\":\"demo@example.com\",\"password\":\"Password123!\"}")
                    .exchange()
                    .expectStatus().isOk();
        }

        webTestClient.post()
                .uri("/api/v1/auth/login")
                .header("X-Forwarded-For", "198.51.100.20")
                .header("Content-Type", "application/json")
                .bodyValue("{\"email\":\"demo@example.com\",\"password\":\"Password123!\"}")
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0")
                .expectBody()
                .jsonPath("$.code").isEqualTo("GATEWAY_RATE_LIMIT_EXCEEDED")
                .jsonPath("$.path").isEqualTo("/api/v1/auth/login");

        assertThat(validateRequestCount.get()).isZero();
    }

    @Test
    void shouldRateLimitProtectedDefaultTrafficPerUser() {
        validateRequestCount.set(0);

        for (int index = 0; index < 2; index++) {
            webTestClient.get()
                    .uri("/api/test/protected/profile")
                    .header("Authorization", bearerToken(DEFAULT_LIMIT_USER_ID))
                    .exchange()
                    .expectStatus().isOk();
        }

        webTestClient.get()
                .uri("/api/test/protected/profile")
                .header("Authorization", bearerToken(DEFAULT_LIMIT_USER_ID))
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0")
                .expectBody()
                .jsonPath("$.code").isEqualTo("GATEWAY_RATE_LIMIT_EXCEEDED")
                .jsonPath("$.path").isEqualTo("/api/test/protected/profile");
    }

    @Test
    void shouldRateLimitOrderRoutesPerUser() {
        validateRequestCount.set(0);

        for (int index = 0; index < 2; index++) {
            webTestClient.get()
                    .uri("/api/v1/orders/123")
                    .header("Authorization", bearerToken(ORDER_LIMIT_USER_ID))
                    .exchange()
                    .expectStatus().isOk();
        }

        webTestClient.get()
                .uri("/api/v1/orders/123")
                .header("Authorization", bearerToken(ORDER_LIMIT_USER_ID))
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0")
                .expectBody()
                .jsonPath("$.code").isEqualTo("GATEWAY_RATE_LIMIT_EXCEEDED")
                .jsonPath("$.path").isEqualTo("/api/v1/orders/123");
    }

    private static String bearerToken(String userId) {
        return "Bearer " + TOKEN_PREFIX + userId;
    }

    private static final class EchoHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();

            if ("/v1/auth/validate".equals(path)) {
                validateRequestCount.incrementAndGet();
                handleValidate(exchange);
                return;
            }

            String correlationId = exchange.getRequestHeaders().getFirst(CORRELATION_HEADER);
            String response;
            if (path.startsWith("/protected/")
                    || path.startsWith("/orders/")
                    || path.startsWith("/v1/orders/")
                    || path.startsWith("/v1/users/")
                    || path.startsWith("/v1/restaurants/")
                    || path.startsWith("/v1/payments/")
                    || path.startsWith("/v1/deliveries/")
                     || path.startsWith("/v1/delivery-agents/")
                     || path.startsWith("/v1/notifications/")) {
                response = "{\"path\":\"" + path
                        + "\",\"correlationId\":\"" + nullToEmpty(correlationId)
                        + "\",\"userId\":\"" + nullToEmpty(exchange.getRequestHeaders().getFirst("X-User-Id"))
                        + "\",\"role\":\"" + nullToEmpty(exchange.getRequestHeaders().getFirst("X-User-Role")) + "\"}";
            } else {
                response = "{\"path\":\"" + path
                        + "\",\"correlationId\":\"" + nullToEmpty(correlationId) + "\"}";
            }

            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] payload = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream responseBody = exchange.getResponseBody()) {
                responseBody.write(payload);
            }
        }

        private void handleValidate(HttpExchange exchange) throws IOException {
            String authorizationHeader = exchange.getRequestHeaders().getFirst("Authorization");
            exchange.getResponseHeaders().add("Content-Type", "application/json");

            if (authorizationHeader != null && authorizationHeader.startsWith("Bearer " + TOKEN_PREFIX)) {
                String userId = authorizationHeader.substring(("Bearer " + TOKEN_PREFIX).length());
                String response = "{\"data\":{\"userId\":\"" + userId
                        + "\",\"email\":\"gateway-test@example.com\",\"role\":\"" + VALID_ROLE
                        + "\",\"expiresAt\":\"2030-01-01T00:00:00Z\"}}";
                writeResponse(exchange, 200, response);
                return;
            }

            writeResponse(exchange, 401,
                    "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Invalid bearer token.\"}");
        }

        private void writeResponse(HttpExchange exchange, int status, String body) throws IOException {
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, payload.length);
            try (OutputStream responseBody = exchange.getResponseBody()) {
                responseBody.write(payload);
            }
        }

        private String nullToEmpty(String value) {
            return value == null ? "" : value;
        }
    }

    @TestConfiguration
    static class ProtectedRouteTestConfiguration {

        @Bean
        RouteLocator protectedRouteLocator(RouteLocatorBuilder builder,
                                           @Value("${cloudkitchenx.gateway.protected-base-url}") String protectedBaseUrl) {
            return builder.routes()
                    .route("protected-test-route", route -> route
                            .path("/api/test/protected/**")
                            .filters(filters -> filters.stripPrefix(2))
                            .uri(protectedBaseUrl))
                    .build();
        }
    }
}


