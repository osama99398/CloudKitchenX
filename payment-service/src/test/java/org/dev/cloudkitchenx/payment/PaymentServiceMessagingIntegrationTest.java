package org.dev.cloudkitchenx.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRequestedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundRequestedEvent;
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

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class PaymentServiceMessagingIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.8.0");
    private static final String PAYMENT_REQUESTS_TOPIC = "payment-requests";
    private static final String PAYMENT_REQUESTS_QUEUE = "payment-requests-queue";
    private static final String PAYMENT_REFUND_REQUESTS_TOPIC = "payment-refund-requests";
    private static final String PAYMENT_REFUND_REQUESTS_QUEUE = "payment-refund-requests-queue";
    private static final String PAYMENT_EVENTS_TOPIC = "payment-events";
    private static final String PAYMENT_EVENTS_QUEUE = "payment-events-queue-it";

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
    private org.dev.cloudkitchenx.payment.application.PaymentApplicationService paymentApplicationService;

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
        registry.add("cloudkitchenx.messaging.aws.payment-requests-queue", () -> PAYMENT_REQUESTS_QUEUE);
        registry.add("cloudkitchenx.messaging.aws.payment-refund-requests-queue", () -> PAYMENT_REFUND_REQUESTS_QUEUE);
        registry.add("cloudkitchenx.messaging.aws.payment-events-topic", () -> PAYMENT_EVENTS_TOPIC);
        registry.add("cloudkitchenx.messaging.aws.consumer-poll-delay-ms", () -> "250");
        registry.add("cloudkitchenx.messaging.aws.consumer-max-messages", () -> "10");
    }

    @BeforeAll
    static void provisionMessagingInfrastructure() {
        try (SnsClient snsClient = snsClient(); SqsClient sqsClient = sqsClient()) {
            String requestsTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(PAYMENT_REQUESTS_TOPIC).build()).topicArn();
            String requestsQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(PAYMENT_REQUESTS_QUEUE).build()).queueUrl();
            String requestsQueueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                            .queueUrl(requestsQueueUrl)
                            .attributeNames(QueueAttributeName.QUEUE_ARN)
                            .build())
                    .attributes()
                    .get(QueueAttributeName.QUEUE_ARN);
            allowTopicToSendToQueue(sqsClient, requestsQueueUrl, requestsQueueArn, requestsTopicArn);
            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(requestsTopicArn)
                    .protocol("sqs")
                    .endpoint(requestsQueueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());

            String refundRequestsTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(PAYMENT_REFUND_REQUESTS_TOPIC).build()).topicArn();
            String refundRequestsQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(PAYMENT_REFUND_REQUESTS_QUEUE).build()).queueUrl();
            String refundRequestsQueueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                            .queueUrl(refundRequestsQueueUrl)
                            .attributeNames(QueueAttributeName.QUEUE_ARN)
                            .build())
                    .attributes()
                    .get(QueueAttributeName.QUEUE_ARN);
            allowTopicToSendToQueue(sqsClient, refundRequestsQueueUrl, refundRequestsQueueArn, refundRequestsTopicArn);
            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(refundRequestsTopicArn)
                    .protocol("sqs")
                    .endpoint(refundRequestsQueueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());

            String eventsTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(PAYMENT_EVENTS_TOPIC).build()).topicArn();
            String eventsQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(PAYMENT_EVENTS_QUEUE).build()).queueUrl();
            String eventsQueueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                            .queueUrl(eventsQueueUrl)
                            .attributeNames(QueueAttributeName.QUEUE_ARN)
                            .build())
                    .attributes()
                    .get(QueueAttributeName.QUEUE_ARN);
            allowTopicToSendToQueue(sqsClient, eventsQueueUrl, eventsQueueArn, eventsTopicArn);
            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(eventsTopicArn)
                    .protocol("sqs")
                    .endpoint(eventsQueueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());
        }
    }

    @BeforeEach
    void clearQueues() {
        drainQueue(PAYMENT_REQUESTS_QUEUE);
        drainQueue(PAYMENT_REFUND_REQUESTS_QUEUE);
        drainQueue(PAYMENT_EVENTS_QUEUE);
    }

    @Test
    void shouldConsumePaymentRequestedAndPublishPaymentCompleted() throws Exception {
        UUID orderId = UUID.randomUUID();
        PaymentRequestedEvent event = new PaymentRequestedEvent(
                orderId,
                "idempotency-" + orderId,
                BigDecimal.valueOf(42.50),
                "SUCCESS",
                Instant.now(),
                "payment-success-correlation"
        );

        publishPaymentRequest(event);

        Message message = waitForEventType("PAYMENT_COMPLETED");
        JsonNode body = objectMapper.readTree(message.body());
        assertThat(body.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(body.path("paymentId").asText()).isNotBlank();
        assertThat(body.path("amount").decimalValue()).isEqualByComparingTo("42.50");

        var paymentRecord = paymentApplicationService.getPaymentForOrder(orderId);
        assertThat(paymentRecord.status().name()).isEqualTo("AUTHORIZED");
    }

    @Test
    void shouldConsumePaymentRequestedAndPublishPaymentFailed() throws Exception {
        UUID orderId = UUID.randomUUID();
        PaymentRequestedEvent event = new PaymentRequestedEvent(
                orderId,
                "idempotency-" + orderId,
                BigDecimal.valueOf(19.95),
                "ALWAYS_FAIL",
                Instant.now(),
                "payment-failure-correlation"
        );

        publishPaymentRequest(event);

        Message message = waitForEventType("PAYMENT_FAILED");
        JsonNode body = objectMapper.readTree(message.body());
        assertThat(body.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(body.path("reasonCode").asText()).contains("Simulated payment gateway failure");

        var paymentRecord = paymentApplicationService.getPaymentForOrder(orderId);
        assertThat(paymentRecord.status().name()).isEqualTo("FAILED");
    }

    @Test
    void shouldConsumePaymentRefundRequestedAndPublishPaymentRefunded() throws Exception {
        UUID orderId = UUID.randomUUID();
        PaymentRequestedEvent paymentRequestedEvent = new PaymentRequestedEvent(
                orderId,
                "idempotency-" + orderId,
                BigDecimal.valueOf(64.25),
                "SUCCESS",
                Instant.now(),
                "payment-refund-seed-correlation"
        );

        publishPaymentRequest(paymentRequestedEvent);
        Message paymentCompleted = waitForEventType("PAYMENT_COMPLETED");
        JsonNode completedBody = objectMapper.readTree(paymentCompleted.body());
        String paymentId = completedBody.path("paymentId").asText();

        PaymentRefundRequestedEvent refundRequestedEvent = new PaymentRefundRequestedEvent(
                orderId,
                UUID.fromString(paymentId),
                "Inventory reservation failed",
                Instant.now(),
                "payment-refund-correlation"
        );

        publishPaymentRefundRequest(refundRequestedEvent);

        Message refundedMessage = waitForEventType("PAYMENT_REFUNDED");
        JsonNode refundedBody = objectMapper.readTree(refundedMessage.body());
        assertThat(refundedBody.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(refundedBody.path("paymentId").asText()).isEqualTo(paymentId);
        assertThat(refundedBody.path("reason").asText()).isEqualTo("Inventory reservation failed");

        var paymentRecord = paymentApplicationService.getPaymentForOrder(orderId);
        assertThat(paymentRecord.status().name()).isEqualTo("REFUNDED");
        assertThat(paymentRecord.lastError()).isEqualTo("Inventory reservation failed");
    }

    private void publishPaymentRequest(PaymentRequestedEvent event) throws Exception {
        try (SnsClient snsClient = snsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder().name(PAYMENT_REQUESTS_TOPIC).build()).topicArn();
            snsClient.publish(PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(objectMapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", stringAttribute("PAYMENT_REQUESTED"),
                            "correlationId", stringAttribute(event.correlationId())
                    ))
                    .build());
        }
    }

    private void publishPaymentRefundRequest(PaymentRefundRequestedEvent event) throws Exception {
        try (SnsClient snsClient = snsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder().name(PAYMENT_REFUND_REQUESTS_TOPIC).build()).topicArn();
            snsClient.publish(PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(objectMapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", stringAttribute("PAYMENT_REFUND_REQUESTED"),
                            "correlationId", stringAttribute(event.correlationId())
                    ))
                    .build());
        }
    }

    private Message waitForEventType(String eventType) throws InterruptedException {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(PAYMENT_EVENTS_QUEUE).build()).queueUrl();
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

    private void drainQueue(String queueName) {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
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

    private static void allowTopicToSendToQueue(SqsClient sqsClient, String queueUrl, String queueArn, String topicArn) {
        String policy = "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Sid\":\"AllowSnsPublish\",\"Effect\":\"Allow\",\"Principal\":\"*\",\"Action\":\"SQS:SendMessage\",\"Resource\":\""
                + queueArn
                + "\",\"Condition\":{\"ArnEquals\":{\"aws:SourceArn\":\""
                + topicArn
                + "\"}}}]}";
        sqsClient.setQueueAttributes(SetQueueAttributesRequest.builder()
                .queueUrl(queueUrl)
                .attributes(Map.of(QueueAttributeName.POLICY, policy))
                .build());
    }

    private static software.amazon.awssdk.services.sns.model.MessageAttributeValue stringAttribute(String value) {
        return software.amazon.awssdk.services.sns.model.MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value)
                .build();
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

