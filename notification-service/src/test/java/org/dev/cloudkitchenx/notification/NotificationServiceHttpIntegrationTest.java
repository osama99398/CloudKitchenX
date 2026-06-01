package org.dev.cloudkitchenx.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.dev.cloudkitchenx.notification.domain.NotificationStatus;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.NotificationRecordEntity;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.SpringDataNotificationRecordRepository;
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

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class NotificationServiceHttpIntegrationTest {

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
    private SpringDataNotificationRecordRepository notificationRecordRepository;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("cloudkitchenx.messaging.aws.enabled", () -> "false");
        registry.add("cloudkitchenx.notification.email.transport", () -> "log");
    }

    @BeforeEach
    void resetState() {
        notificationRecordRepository.deleteAll();
    }

    @Test
    void shouldReturnNotificationHistoryToOwningCustomerInNewestFirstOrder() throws Exception {
        UUID userId = UUID.randomUUID();
        persistRecord(userId, NotificationChannel.EMAIL, "ORDER_CONFIRMED", "customer@example.com", "older-body");
        Thread.sleep(10);
        persistRecord(userId, NotificationChannel.SMS, "ORDER_DELIVERED", "sms:user:" + userId, "newer-body");

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/notifications/users/" + userId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(userId.toString(), "CUSTOMER")),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.at("/data").isArray()).isTrue();
        assertThat(body.at("/data").size()).isEqualTo(2);
        assertThat(body.at("/data/0/eventType").asText()).isEqualTo("ORDER_DELIVERED");
        assertThat(body.at("/data/0/channel").asText()).isEqualTo("SMS");
        assertThat(body.at("/data/1/eventType").asText()).isEqualTo("ORDER_CONFIRMED");
    }

    @Test
    void shouldAllowPlatformAdminToAccessAnotherUsersNotifications() throws Exception {
        UUID userId = UUID.randomUUID();
        persistRecord(userId, NotificationChannel.EMAIL, "USER_REGISTERED", "customer@example.com", "welcome-body");

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/notifications/users/" + userId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(UUID.randomUUID().toString(), "PLATFORM_ADMIN")),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.at("/data/0/userId").asText()).isEqualTo(userId.toString());
    }

    @Test
    void shouldRejectAnotherCustomerFromAccessingForeignNotificationHistory() throws Exception {
        UUID userId = UUID.randomUUID();
        persistRecord(userId, NotificationChannel.EMAIL, "USER_REGISTERED", "customer@example.com", "welcome-body");

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/notifications/users/" + userId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(UUID.randomUUID().toString(), "CUSTOMER")),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("code").asText()).isEqualTo("NOTIFICATION_ACCESS_FORBIDDEN");
    }

    @Test
    void shouldRejectUnauthenticatedCaller() {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/notifications/users/" + UUID.randomUUID()),
                HttpMethod.GET,
                HttpEntity.EMPTY,
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private void persistRecord(UUID userId,
                               NotificationChannel channel,
                               String eventType,
                               String recipient,
                               String body) {
        NotificationRecordEntity entity = new NotificationRecordEntity();
        entity.setNotificationId(UUID.randomUUID());
        entity.setUserId(userId);
        entity.setChannel(channel);
        entity.setEventType(eventType);
        entity.setStatus(NotificationStatus.SENT);
        entity.setRecipient(recipient);
        entity.setSubject(eventType + " subject");
        entity.setBody(body);
        entity.setSourceEventKey(eventType + ":" + UUID.randomUUID());
        entity.setCorrelationId("notification-http-test");
        entity.setSentAt(Instant.now());
        notificationRecordRepository.save(entity);
    }

    private HttpHeaders forwardedHeaders(String userId, String role) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", userId);
        headers.set("X-User-Role", role);
        headers.set("X-Correlation-Id", "notification-http-test-" + Duration.ofNanos(System.nanoTime()).toMillis());
        return headers;
    }

    private String baseUrl(String path) {
        return "http://localhost:" + port + path;
    }
}

