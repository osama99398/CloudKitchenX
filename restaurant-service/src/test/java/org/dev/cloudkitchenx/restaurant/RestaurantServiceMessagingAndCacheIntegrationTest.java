package org.dev.cloudkitchenx.restaurant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.restaurant.application.InventoryApplicationService;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.CreateTopicRequest;
import software.amazon.awssdk.services.sns.model.SubscribeRequest;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SetQueueAttributesRequest;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RestaurantServiceMessagingAndCacheIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.8.0");
    private static final DockerImageName REDIS_IMAGE = DockerImageName.parse("redis:7.4-alpine");
    private static final String RESTAURANT_EVENTS_TOPIC = "restaurant-events";
    private static final String RESTAURANT_EVENTS_QUEUE = "restaurant-events-queue";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(POSTGRES_IMAGE)
            .withDatabaseName("cloudkitchenx")
            .withUsername("cloudkitchenx")
            .withPassword("cloudkitchenx_dev");

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(LOCALSTACK_IMAGE)
            .withServices(LocalStackContainer.Service.SNS, LocalStackContainer.Service.SQS);

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(REDIS_IMAGE)
            .withExposedPorts(6379);

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private InventoryApplicationService inventoryApplicationService;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("cloudkitchenx.messaging.aws.enabled", () -> "true");
        registry.add("cloudkitchenx.messaging.aws.endpoint", () -> LOCALSTACK.getEndpointOverride(LocalStackContainer.Service.SNS).toString());
        registry.add("cloudkitchenx.messaging.aws.region", LOCALSTACK::getRegion);
        registry.add("cloudkitchenx.messaging.aws.access-key", LOCALSTACK::getAccessKey);
        registry.add("cloudkitchenx.messaging.aws.secret-key", LOCALSTACK::getSecretKey);
        registry.add("cloudkitchenx.messaging.aws.restaurant-events-topic", () -> RESTAURANT_EVENTS_TOPIC);
        registry.add("spring.cache.type", () -> "redis");
        registry.add("spring.cache.redis.time-to-live", () -> "600000");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @BeforeAll
    static void provisionMessagingInfrastructure() {
        try (SnsClient snsClient = snsClient(); SqsClient sqsClient = sqsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder()
                    .name(RESTAURANT_EVENTS_TOPIC)
                    .build()).topicArn();
            String queueUrl = sqsClient.createQueue(CreateQueueRequest.builder()
                    .queueName(RESTAURANT_EVENTS_QUEUE)
                    .build()).queueUrl();
            String queueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                            .queueUrl(queueUrl)
                            .attributeNames(QueueAttributeName.QUEUE_ARN)
                            .build())
                    .attributes()
                    .get(QueueAttributeName.QUEUE_ARN);

            String policy = "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Sid\":\"AllowSnsPublish\",\"Effect\":\"Allow\",\"Principal\":\"*\",\"Action\":\"SQS:SendMessage\",\"Resource\":\""
                    + queueArn
                    + "\",\"Condition\":{\"ArnEquals\":{\"aws:SourceArn\":\""
                    + topicArn
                    + "\"}}}]}";
            sqsClient.setQueueAttributes(SetQueueAttributesRequest.builder()
                    .queueUrl(queueUrl)
                    .attributes(Map.of(QueueAttributeName.POLICY, policy))
                    .build());

            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(topicArn)
                    .protocol("sqs")
                    .endpoint(queueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());
        }
    }

    @BeforeEach
    void clearState() {
        Set<String> keys = stringRedisTemplate.keys("*");
        if (keys != null && !keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
        drainQueue();
    }

    @Test
    void shouldCacheRestaurantLookupsInRedisAndPublishMenuUpdatedEvent() throws Exception {
        UUID ownerUserId = UUID.randomUUID();
        HttpHeaders ownerHeaders = forwardedHeaders(ownerUserId.toString(), "RESTAURANT_ADMIN", "restaurant-cache-correlation");

        String restaurantId = createRestaurant(ownerUserId, ownerHeaders);

        ResponseEntity<String> addMenuResponse = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/menu-items"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "name", "Paneer Biryani",
                        "description", "Fragrant rice with paneer",
                        "price", 11.49,
                        "available", true
                ), ownerHeaders),
                String.class
        );

        assertThat(addMenuResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode addMenuBody = objectMapper.readTree(addMenuResponse.getBody());
        String menuItemId = addMenuBody.at("/data/menuItems/0/menuItemId").asText();

        restTemplate.exchange(baseUrl("/v1/restaurants/" + restaurantId), HttpMethod.GET, new HttpEntity<>(ownerHeaders), String.class);
        restTemplate.exchange(baseUrl("/v1/restaurants/" + restaurantId), HttpMethod.GET, new HttpEntity<>(ownerHeaders), String.class);

        Set<String> cacheKeys = stringRedisTemplate.keys("*restaurants*" + restaurantId + "*");
        assertThat(cacheKeys).isNotNull();
        assertThat(cacheKeys).isNotEmpty();

        Message menuUpdatedMessage = waitForEventType("MENU_UPDATED");
        JsonNode menuUpdatedBody = objectMapper.readTree(menuUpdatedMessage.body());
        assertThat(menuUpdatedBody.path("restaurantId").asText()).isEqualTo(restaurantId);
        assertThat(menuUpdatedBody.path("menuItemId").asText()).isEqualTo(menuItemId);
        assertThat(menuUpdatedBody.path("changeType").asText()).isEqualTo("ADDED");
        assertThat(menuUpdatedMessage.messageAttributes().get("eventType").stringValue()).isEqualTo("MENU_UPDATED");
    }

    @Test
    void shouldPublishInventoryReservedAndFailureEvents() throws Exception {
        UUID ownerUserId = UUID.randomUUID();
        HttpHeaders ownerHeaders = forwardedHeaders(ownerUserId.toString(), "RESTAURANT_ADMIN", "restaurant-inventory-correlation");

        String restaurantId = createRestaurant(ownerUserId, ownerHeaders);
        String menuItemId = addMenuItem(restaurantId, ownerHeaders);
        String inventoryItemId = createInventoryItem(restaurantId, menuItemId, ownerHeaders);

        inventoryApplicationService.reserveInventory(UUID.fromString(restaurantId),
                java.util.List.of(new InventoryApplicationService.InventoryReservationRequest(UUID.fromString(menuItemId), 2)));

        Message reservedMessage = waitForEventType("INVENTORY_RESERVED");
        JsonNode reservedBody = objectMapper.readTree(reservedMessage.body());
        assertThat(reservedBody.path("restaurantId").asText()).isEqualTo(restaurantId);
        assertThat(reservedBody.path("inventoryItemId").asText()).isEqualTo(inventoryItemId);
        assertThat(reservedBody.path("reservedQuantity").asInt()).isEqualTo(2);
        assertThat(reservedBody.path("remainingQuantity").asInt()).isEqualTo(3);

        assertThatThrownBy(() -> inventoryApplicationService.reserveInventory(
                UUID.fromString(restaurantId),
                java.util.List.of(new InventoryApplicationService.InventoryReservationRequest(UUID.fromString(menuItemId), 99))
        )).isInstanceOf(DomainException.class)
                .hasMessageContaining("Insufficient stock");

        Message failedMessage = waitForEventType("INVENTORY_RESERVATION_FAILED");
        JsonNode failedBody = objectMapper.readTree(failedMessage.body());
        assertThat(failedBody.path("restaurantId").asText()).isEqualTo(restaurantId);
        assertThat(failedBody.path("menuItemId").asText()).isEqualTo(menuItemId);
        assertThat(failedBody.path("reasonCode").asText()).isEqualTo("INVENTORY_INSUFFICIENT_STOCK");
    }

    private String createRestaurant(UUID ownerUserId, HttpHeaders ownerHeaders) throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/restaurants"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "ownerUserId", ownerUserId,
                        "name", "Cloud Kitchen Test House",
                        "cuisine", "Indian"
                ), ownerHeaders),
                String.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(response.getBody()).at("/data/restaurantId").asText();
    }

    private String addMenuItem(String restaurantId, HttpHeaders ownerHeaders) throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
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
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(response.getBody()).at("/data/menuItems/0/menuItemId").asText();
    }

    private String createInventoryItem(String restaurantId, String menuItemId, HttpHeaders ownerHeaders) throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl("/v1/restaurants/" + restaurantId + "/inventory-items"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "menuItemId", menuItemId,
                        "itemName", "Chicken Biryani",
                        "availableQuantity", 5,
                        "reorderThreshold", 1
                ), ownerHeaders),
                String.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(response.getBody()).at("/data/inventoryItemId").asText();
    }

    private HttpHeaders forwardedHeaders(String userId, String role, String correlationId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", userId);
        headers.set("X-User-Role", role);
        headers.set("X-Correlation-Id", correlationId);
        return headers;
    }

    private Message waitForEventType(String eventType) throws InterruptedException {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder()
                            .queueName(RESTAURANT_EVENTS_QUEUE)
                            .build())
                    .queueUrl();
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(10)
                        .messageAttributeNames("All")
                        .waitTimeSeconds(2)
                        .build());
                for (Message message : response.messages()) {
                    String currentEventType = message.messageAttributes().get("eventType").stringValue();
                    sqsClient.deleteMessage(DeleteMessageRequest.builder()
                            .queueUrl(queueUrl)
                            .receiptHandle(message.receiptHandle())
                            .build());
                    if (eventType.equals(currentEventType)) {
                        return message;
                    }
                }
                Thread.sleep(200);
            }
        }
        throw new AssertionError("Timed out waiting for event type " + eventType);
    }

    private void drainQueue() {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder()
                            .queueName(RESTAURANT_EVENTS_QUEUE)
                            .build())
                    .queueUrl();
            for (int attempt = 0; attempt < 5; attempt++) {
                var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(10)
                        .waitTimeSeconds(1)
                        .messageAttributeNames("All")
                        .build());
                if (response.messages().isEmpty()) {
                    return;
                }
                response.messages().forEach(message -> sqsClient.deleteMessage(DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build()));
            }
        }
    }

    private String baseUrl(String path) {
        return "http://localhost:" + port + path;
    }

    private static SnsClient snsClient() {
        return SnsClient.builder()
                .endpointOverride(LOCALSTACK.getEndpointOverride(LocalStackContainer.Service.SNS))
                .region(Region.of(LOCALSTACK.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
                        LOCALSTACK.getAccessKey(),
                        LOCALSTACK.getSecretKey()
                )))
                .build();
    }

    private static SqsClient sqsClient() {
        return SqsClient.builder()
                .endpointOverride(LOCALSTACK.getEndpointOverride(LocalStackContainer.Service.SQS))
                .region(Region.of(LOCALSTACK.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
                        LOCALSTACK.getAccessKey(),
                        LOCALSTACK.getSecretKey()
                )))
                .build();
    }
}

