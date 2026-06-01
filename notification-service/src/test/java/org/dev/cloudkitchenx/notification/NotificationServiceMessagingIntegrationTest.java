package org.dev.cloudkitchenx.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.NotificationRecordEntity;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.SpringDataNotificationRecordRepository;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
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

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class NotificationServiceMessagingIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.8.0");
    private static final String ORDER_EVENTS_TOPIC = "order-events";
    private static final String PAYMENT_EVENTS_TOPIC = "payment-events";
    private static final String DELIVERY_EVENTS_TOPIC = "delivery-events";
    private static final String USER_REGISTERED_TOPIC = "user-registered-events";
    private static final String NOTIFICATION_QUEUE = "notification-queue-it";

    private static final Map<UUID, StubUserProfile> USER_PROFILES = new ConcurrentHashMap<>();
    private static final Map<UUID, UUID> ORDER_OWNERS = new ConcurrentHashMap<>();
    private static HttpServer downstreamServer;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(POSTGRES_IMAGE)
            .withDatabaseName("cloudkitchenx")
            .withUsername("cloudkitchenx")
            .withPassword("cloudkitchenx_dev");

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(LOCALSTACK_IMAGE)
            .withServices(LocalStackContainer.Service.SNS, LocalStackContainer.Service.SQS);

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpringDataNotificationRecordRepository notificationRecordRepository;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) throws IOException {
        ensureDownstreamServerStarted();
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("cloudkitchenx.messaging.aws.enabled", () -> "true");
        registry.add("cloudkitchenx.messaging.aws.endpoint", () -> LOCALSTACK.getEndpointOverride(LocalStackContainer.Service.SNS).toString());
        registry.add("cloudkitchenx.messaging.aws.region", LOCALSTACK::getRegion);
        registry.add("cloudkitchenx.messaging.aws.access-key", LOCALSTACK::getAccessKey);
        registry.add("cloudkitchenx.messaging.aws.secret-key", LOCALSTACK::getSecretKey);
        registry.add("cloudkitchenx.messaging.aws.notification-queue", () -> NOTIFICATION_QUEUE);
        registry.add("cloudkitchenx.messaging.aws.consumer-poll-delay-ms", () -> "250");
        registry.add("cloudkitchenx.messaging.aws.consumer-max-messages", () -> "10");
        registry.add("cloudkitchenx.notification.user-service-base-url", () -> "http://localhost:" + downstreamServer.getAddress().getPort());
        registry.add("cloudkitchenx.notification.order-service-base-url", () -> "http://localhost:" + downstreamServer.getAddress().getPort());
        registry.add("cloudkitchenx.notification.email.transport", () -> "log");
    }

    @BeforeAll
    static void provisionInfrastructure() throws IOException {
        ensureDownstreamServerStarted();
        try (SnsClient snsClient = snsClient(); SqsClient sqsClient = sqsClient()) {
            String orderTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(ORDER_EVENTS_TOPIC).build()).topicArn();
            String paymentTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(PAYMENT_EVENTS_TOPIC).build()).topicArn();
            String deliveryTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(DELIVERY_EVENTS_TOPIC).build()).topicArn();
            String userRegisteredTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(USER_REGISTERED_TOPIC).build()).topicArn();

            String queueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(NOTIFICATION_QUEUE).build()).queueUrl();
            String queueArn = queueArn(sqsClient, queueUrl);
            allowTopicsToSendToQueue(sqsClient, queueUrl, queueArn, List.of(orderTopicArn, paymentTopicArn, deliveryTopicArn, userRegisteredTopicArn));

            subscribe(snsClient, orderTopicArn, queueArn);
            subscribe(snsClient, paymentTopicArn, queueArn);
            subscribe(snsClient, deliveryTopicArn, queueArn);
            subscribe(snsClient, userRegisteredTopicArn, queueArn);
        }
    }

    @AfterAll
    static void stopDownstreamServer() {
        if (downstreamServer != null) {
            downstreamServer.stop(0);
        }
    }

    @BeforeEach
    void resetState() {
        notificationRecordRepository.deleteAll();
        USER_PROFILES.clear();
        ORDER_OWNERS.clear();
        drainQueue();
    }

    @Test
    void shouldConsumeSupportedEventsAndPersistNotificationHistory() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        USER_PROFILES.put(userId, new StubUserProfile(userId, "customer@example.com", "Customer One"));
        ORDER_OWNERS.put(orderId, userId);

        publish(USER_REGISTERED_TOPIC, "USER_REGISTERED", new UserRegisteredEvent(
                userId,
                "customer@example.com",
                "Customer One",
                PlatformRole.CUSTOMER,
                Instant.parse("2026-05-31T09:00:00Z"),
                "notification-user-registered"
        ), "notification-user-registered");
        publish(ORDER_EVENTS_TOPIC, "ORDER_CONFIRMED", new OrderConfirmedEvent(
                orderId,
                userId,
                UUID.randomUUID(),
                Instant.parse("2026-05-31T09:01:00Z"),
                "notification-order-confirmed"
        ), "notification-order-confirmed");
        publish(PAYMENT_EVENTS_TOPIC, "PAYMENT_FAILED", new PaymentFailedEvent(
                orderId,
                paymentId,
                BigDecimal.valueOf(42.50),
                2,
                "CARD_DECLINED",
                Instant.parse("2026-05-31T09:02:00Z"),
                "notification-payment-failed"
        ), "notification-payment-failed");
        publish(DELIVERY_EVENTS_TOPIC, "AGENT_ASSIGNED", new DeliveryAgentAssignedEvent(
                assignmentId,
                orderId,
                UUID.randomUUID(),
                "Rider One",
                "+1-555-0199",
                Instant.parse("2026-05-31T09:20:00Z"),
                Instant.parse("2026-05-31T09:05:00Z"),
                "notification-agent-assigned"
        ), "notification-agent-assigned");
        publish(DELIVERY_EVENTS_TOPIC, "ORDER_DELIVERED", new OrderDeliveredEvent(
                assignmentId,
                orderId,
                UUID.randomUUID(),
                Instant.parse("2026-05-31T09:40:00Z"),
                "notification-order-delivered"
        ), "notification-order-delivered");

        await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(250)).untilAsserted(() ->
                assertThat(notificationRecordRepository.findByUserIdOrderByCreatedAtDesc(userId)).hasSize(6));

        List<NotificationRecordEntity> records = notificationRecordRepository.findByUserIdOrderByCreatedAtDesc(userId);
        assertThat(records).extracting(NotificationRecordEntity::getEventType)
                .containsExactlyInAnyOrder("USER_REGISTERED", "ORDER_CONFIRMED", "PAYMENT_FAILED", "AGENT_ASSIGNED", "ORDER_DELIVERED", "ORDER_DELIVERED");
        assertThat(records).filteredOn(record -> record.getEventType().equals("ORDER_DELIVERED"))
                .extracting(record -> record.getChannel().name())
                .containsExactlyInAnyOrder("EMAIL", "SMS");
        assertThat(records).allMatch(record -> record.getStatus().name().equals("SENT"));
        assertThat(findRecord(records, "AGENT_ASSIGNED", NotificationChannel.SMS).getBody()).contains("Rider One");
        assertThat(findRecord(records, "PAYMENT_FAILED", NotificationChannel.EMAIL).getBody()).contains("CARD_DECLINED");
        assertThat(findRecord(records, "ORDER_CONFIRMED", NotificationChannel.EMAIL).getRecipient()).isEqualTo("customer@example.com");
        assertThat(findRecord(records, "ORDER_DELIVERED", NotificationChannel.SMS).getRecipient()).isEqualTo("sms:user:" + userId);
    }

    @Test
    void shouldBeIdempotentPerSourceEventAndChannel() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        USER_PROFILES.put(userId, new StubUserProfile(userId, "customer-two@example.com", "Customer Two"));
        ORDER_OWNERS.put(orderId, userId);

        OrderDeliveredEvent event = new OrderDeliveredEvent(
                assignmentId,
                orderId,
                UUID.randomUUID(),
                Instant.parse("2026-05-31T11:15:00Z"),
                "notification-order-delivered-duplicate"
        );
        publish(DELIVERY_EVENTS_TOPIC, "ORDER_DELIVERED", event, event.correlationId());
        publish(DELIVERY_EVENTS_TOPIC, "ORDER_DELIVERED", event, event.correlationId());

        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250)).untilAsserted(() -> {
            List<NotificationRecordEntity> records = notificationRecordRepository.findByUserIdOrderByCreatedAtDesc(userId);
            assertThat(records).hasSize(2);
            assertThat(records).extracting(NotificationRecordEntity::getChannel)
                    .containsExactlyInAnyOrder(NotificationChannel.EMAIL, NotificationChannel.SMS);
        });
    }

    private NotificationRecordEntity findRecord(List<NotificationRecordEntity> records,
                                                String eventType,
                                                NotificationChannel channel) {
        return records.stream()
                .filter(record -> record.getEventType().equals(eventType) && record.getChannel() == channel)
                .findFirst()
                .orElseThrow();
    }

    private void publish(String topicName, String eventType, Object payload, String correlationId) throws Exception {
        try (SnsClient snsClient = snsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder().name(topicName).build()).topicArn();
            snsClient.publish(PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(objectMapper.writeValueAsString(payload))
                    .messageAttributes(Map.of(
                            "eventType", stringAttribute(eventType),
                            "correlationId", stringAttribute(correlationId)
                    ))
                    .build());
        }
    }

    private void drainQueue() {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(NOTIFICATION_QUEUE).build()).queueUrl();
            while (true) {
                var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(10)
                        .waitTimeSeconds(1)
                        .build());
                if (response.messages().isEmpty()) {
                    return;
                }
                for (Message message : response.messages()) {
                    sqsClient.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void ensureDownstreamServerStarted() throws IOException {
        if (downstreamServer != null) {
            return;
        }
        downstreamServer = HttpServer.create(new InetSocketAddress(findAvailablePort()), 0);
        downstreamServer.createContext("/", new DownstreamStubHandler());
        downstreamServer.start();
    }

    private static int findAvailablePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to allocate downstream stub port", exception);
        }
    }

    private static void subscribe(SnsClient snsClient, String topicArn, String queueArn) {
        snsClient.subscribe(SubscribeRequest.builder()
                .topicArn(topicArn)
                .protocol("sqs")
                .endpoint(queueArn)
                .attributes(Map.of("RawMessageDelivery", "true"))
                .build());
    }

    private static void allowTopicsToSendToQueue(SqsClient sqsClient,
                                                 String queueUrl,
                                                 String queueArn,
                                                 List<String> topicArns) {
        List<String> statements = new ArrayList<>();
        for (int index = 0; index < topicArns.size(); index++) {
            statements.add("""
                    {
                      \"Sid\": \"AllowSnsPublish%s\",
                      \"Effect\": \"Allow\",
                      \"Principal\": \"*\",
                      \"Action\": \"SQS:SendMessage\",
                      \"Resource\": \"%s\",
                      \"Condition\": {
                        \"ArnEquals\": {
                          \"aws:SourceArn\": \"%s\"
                        }
                      }
                    }
                    """.formatted(index, queueArn, topicArns.get(index)).trim());
        }
        String policy = "{\"Version\":\"2012-10-17\",\"Statement\":[" + String.join(",", statements) + "]}";
        sqsClient.setQueueAttributes(SetQueueAttributesRequest.builder()
                .queueUrl(queueUrl)
                .attributes(Map.of(QueueAttributeName.POLICY, policy))
                .build());
    }

    private static String queueArn(SqsClient sqsClient, String queueUrl) {
        return sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                        .queueUrl(queueUrl)
                        .attributeNames(QueueAttributeName.QUEUE_ARN)
                        .build())
                .attributes()
                .get(QueueAttributeName.QUEUE_ARN);
    }

    private static MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder().dataType("String").stringValue(value).build();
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

    private record StubUserProfile(UUID userId, String email, String fullName) {
    }

    private static final class DownstreamStubHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/v1/users/")) {
                handleUserProfile(exchange, UUID.fromString(path.substring("/v1/users/".length())));
                return;
            }
            if (path.startsWith("/v1/orders/")) {
                String orderIdValue = path.substring("/v1/orders/".length());
                if (orderIdValue.contains("/")) {
                    orderIdValue = orderIdValue.substring(0, orderIdValue.indexOf('/'));
                }
                handleOrder(exchange, UUID.fromString(orderIdValue));
                return;
            }
            writeResponse(exchange, 404, "{\"code\":\"NOT_FOUND\"}");
        }

        private void handleUserProfile(HttpExchange exchange, UUID userId) throws IOException {
            StubUserProfile userProfile = USER_PROFILES.get(userId);
            if (userProfile == null) {
                writeResponse(exchange, 404, "{\"code\":\"USER_NOT_FOUND\"}");
                return;
            }
            String body = "{\"data\":{\"userId\":\"" + userId
                    + "\",\"email\":\"" + userProfile.email()
                    + "\",\"fullName\":\"" + userProfile.fullName()
                    + "\",\"role\":\"CUSTOMER\",\"addresses\":[],\"createdAt\":\"2030-01-01T00:00:00Z\"}}";
            writeResponse(exchange, 200, body);
        }

        private void handleOrder(HttpExchange exchange, UUID orderId) throws IOException {
            UUID userId = ORDER_OWNERS.get(orderId);
            if (userId == null) {
                writeResponse(exchange, 404, "{\"code\":\"ORDER_NOT_FOUND\"}");
                return;
            }
            String body = "{\"data\":{\"orderId\":\"" + orderId
                    + "\",\"customerUserId\":\"" + userId
                    + "\",\"restaurantId\":\"" + UUID.randomUUID()
                    + "\",\"idempotencyKey\":\"test-idempotency\",\"status\":\"CONFIRMED\",\"paymentId\":\"" + UUID.randomUUID()
                    + "\",\"failureReason\":null,\"totalAmount\":42.50,\"orderLines\":[],\"createdAt\":\"2030-01-01T00:00:00Z\",\"updatedAt\":\"2030-01-01T00:05:00Z\"}}";
            writeResponse(exchange, 200, body);
        }

        private void writeResponse(HttpExchange exchange, int status, String body) throws IOException {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, payload.length);
            try (OutputStream responseBody = exchange.getResponseBody()) {
                responseBody.write(payload);
            }
        }
    }
}

