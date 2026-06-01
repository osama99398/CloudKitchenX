package org.dev.cloudkitchenx.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PaymentServiceHttpIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(POSTGRES_IMAGE)
            .withDatabaseName("cloudkitchenx")
            .withUsername("cloudkitchenx")
            .withPassword("cloudkitchenx_dev");

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private org.dev.cloudkitchenx.payment.application.PaymentApplicationService paymentApplicationService;

    private UUID orderId;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("cloudkitchenx.messaging.aws.enabled", () -> "false");
    }

    @BeforeEach
    void setUpPayment() {
        orderId = UUID.randomUUID();
        paymentApplicationService.processPayment(orderId, "idempotency-" + orderId, BigDecimal.valueOf(29.99),
                org.dev.cloudkitchenx.payment.domain.PaymentSimulationMode.SUCCESS);
    }

    @Test
    void shouldReturnPaymentForOrderToAuthenticatedCaller() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/payments/orders/" + orderId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(UUID.randomUUID().toString(), "CUSTOMER")),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.at("/data/orderId").asText()).isEqualTo(orderId.toString());
        assertThat(body.at("/data/status").asText()).isEqualTo("AUTHORIZED");
        assertThat(body.at("/data/externalReference").asText()).startsWith("PAY-");
    }

    @Test
    void shouldRejectUnauthenticatedCaller() {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/payments/orders/" + orderId),
                HttpMethod.GET,
                HttpEntity.EMPTY,
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnNotFoundForUnknownOrder() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/payments/orders/" + UUID.randomUUID()),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(UUID.randomUUID().toString(), "PLATFORM_ADMIN")),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("code").asText()).isEqualTo("PAYMENT_NOT_FOUND");
    }

    private HttpHeaders forwardedHeaders(String userId, String role) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", userId);
        headers.set("X-User-Role", role);
        headers.set("X-Correlation-Id", "payment-http-test-" + Duration.ofNanos(System.nanoTime()).toMillis());
        return headers;
    }

    private String baseUrl(String path) {
        return "http://localhost:" + port + path;
    }
}

