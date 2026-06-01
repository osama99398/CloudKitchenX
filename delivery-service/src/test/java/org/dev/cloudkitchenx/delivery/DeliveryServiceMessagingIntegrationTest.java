package org.dev.cloudkitchenx.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.delivery.application.DeliveryApplicationService;
import org.dev.cloudkitchenx.delivery.domain.DeliveryAgentStatus;
import org.dev.cloudkitchenx.delivery.domain.DeliveryStatus;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.DeliveryAssignmentEntity;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAgentRepository;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAssignmentRepository;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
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

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class DeliveryServiceMessagingIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.8.0");
    private static final String ORDER_EVENTS_TOPIC = "order-events";
    private static final String ORDER_EVENTS_QUEUE = "order-events-queue";
    private static final String DELIVERY_EVENTS_TOPIC = "delivery-events";
    private static final String DELIVERY_EVENTS_QUEUE = "delivery-events-queue-it";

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
    private DeliveryApplicationService deliveryApplicationService;

    @Autowired
    private SpringDataDeliveryAssignmentRepository deliveryAssignmentRepository;

    @Autowired
    private SpringDataDeliveryAgentRepository deliveryAgentRepository;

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
        registry.add("cloudkitchenx.messaging.aws.order-events-queue", () -> ORDER_EVENTS_QUEUE);
        registry.add("cloudkitchenx.messaging.aws.delivery-events-topic", () -> DELIVERY_EVENTS_TOPIC);
        registry.add("cloudkitchenx.messaging.aws.consumer-poll-delay-ms", () -> "250");
        registry.add("cloudkitchenx.messaging.aws.consumer-max-messages", () -> "10");
    }

    @BeforeAll
    static void provisionMessagingInfrastructure() {
        try (SnsClient snsClient = snsClient(); SqsClient sqsClient = sqsClient()) {
            String orderTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(ORDER_EVENTS_TOPIC).build()).topicArn();
            String orderQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(ORDER_EVENTS_QUEUE).build()).queueUrl();
            String orderQueueArn = queueArn(sqsClient, orderQueueUrl);
            allowTopicToSendToQueue(sqsClient, orderQueueUrl, orderQueueArn, orderTopicArn);
            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(orderTopicArn)
                    .protocol("sqs")
                    .endpoint(orderQueueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());

            String deliveryTopicArn = snsClient.createTopic(CreateTopicRequest.builder().name(DELIVERY_EVENTS_TOPIC).build()).topicArn();
            String deliveryQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(DELIVERY_EVENTS_QUEUE).build()).queueUrl();
            String deliveryQueueArn = queueArn(sqsClient, deliveryQueueUrl);
            allowTopicToSendToQueue(sqsClient, deliveryQueueUrl, deliveryQueueArn, deliveryTopicArn);
            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(deliveryTopicArn)
                    .protocol("sqs")
                    .endpoint(deliveryQueueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());
        }
    }

    @BeforeEach
    void resetState() {
        deliveryAssignmentRepository.deleteAll();
        deliveryAgentRepository.deleteAll();
        drainQueue(ORDER_EVENTS_QUEUE);
        drainQueue(DELIVERY_EVENTS_QUEUE);
    }

    @Test
    void shouldConsumeOrderConfirmedAndPublishDeliveryLifecycleEvents() throws Exception {
        deliveryApplicationService.registerAgent("Messaging Rider", "+1-555-0222");

        UUID orderId = UUID.randomUUID();
        publishOrderConfirmed(new OrderConfirmedEvent(
                orderId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                Instant.now(),
                "delivery-order-confirmed-correlation"
        ));

        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250)).untilAsserted(() ->
                assertThat(deliveryAssignmentRepository.findByOrderId(orderId)).isPresent());
        DeliveryAssignmentEntity assignment = deliveryAssignmentRepository.findByOrderId(orderId).orElseThrow();

        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.AGENT_ASSIGNED);
        assertThat(assignment.getAgentId()).isNotNull();

        Message agentAssigned = waitForEventType("AGENT_ASSIGNED");
        JsonNode assignedBody = objectMapper.readTree(agentAssigned.body());
        assertThat(assignedBody.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(assignedBody.path("assignmentId").asText()).isEqualTo(assignment.getAssignmentId().toString());

        CorrelationContext.set("delivery-status-dispatched-correlation");
        deliveryApplicationService.updateAssignmentStatus(assignment.getAssignmentId(), DeliveryStatus.DISPATCHED, null);
        CorrelationContext.clear();
        Message dispatched = waitForEventType("ORDER_DISPATCHED");
        assertThat(objectMapper.readTree(dispatched.body()).path("orderId").asText()).isEqualTo(orderId.toString());

        CorrelationContext.set("delivery-status-picked-up-correlation");
        deliveryApplicationService.updateAssignmentStatus(assignment.getAssignmentId(), DeliveryStatus.PICKED_UP, null);
        CorrelationContext.clear();
        Message pickedUp = waitForEventType("ORDER_PICKED_UP");
        assertThat(objectMapper.readTree(pickedUp.body()).path("orderId").asText()).isEqualTo(orderId.toString());

        CorrelationContext.set("delivery-status-delivered-correlation");
        deliveryApplicationService.updateAssignmentStatus(assignment.getAssignmentId(), DeliveryStatus.DELIVERED, null);
        CorrelationContext.clear();
        Message delivered = waitForEventType("ORDER_DELIVERED");
        JsonNode deliveredBody = objectMapper.readTree(delivered.body());
        assertThat(deliveredBody.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(deliveredBody.path("assignmentId").asText()).isEqualTo(assignment.getAssignmentId().toString());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            DeliveryAssignmentEntity reloadedAssignment = deliveryAssignmentRepository.findById(assignment.getAssignmentId()).orElseThrow();
            assertThat(reloadedAssignment.getStatus()).isEqualTo(DeliveryStatus.DELIVERED);
            assertThat(deliveryAgentRepository.findById(reloadedAssignment.getAgentId()).orElseThrow().getCurrentStatus())
                    .isEqualTo(DeliveryAgentStatus.AVAILABLE);
        });
    }

    private void publishOrderConfirmed(OrderConfirmedEvent event) throws Exception {
        try (SnsClient snsClient = snsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder().name(ORDER_EVENTS_TOPIC).build()).topicArn();
            snsClient.publish(PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(objectMapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", stringAttribute("ORDER_CONFIRMED"),
                            "correlationId", stringAttribute(event.correlationId())
                    ))
                    .build());
        }
    }

    private Message waitForEventType(String eventType) {
        return await().atMost(Duration.ofSeconds(15))
                .pollInterval(Duration.ofMillis(250))
                .until(() -> receiveExpectedMessage(eventType), java.util.Objects::nonNull);
    }

    private Message receiveExpectedMessage(String eventType) {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(DELIVERY_EVENTS_QUEUE).build()).queueUrl();
            var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .maxNumberOfMessages(10)
                    .messageAttributeNames("All")
                    .waitTimeSeconds(1)
                    .build());
            for (Message message : response.messages()) {
                software.amazon.awssdk.services.sqs.model.MessageAttributeValue eventTypeAttribute = message.messageAttributes().get("eventType");
                String actualEventType = eventTypeAttribute == null ? "" : eventTypeAttribute.stringValue();
                if (eventType.equals(actualEventType)) {
                    sqsClient.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
                    return message;
                }
            }
            return null;
        }
    }

    private void drainQueue(String queueName) {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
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

    private static void allowTopicToSendToQueue(SqsClient sqsClient,
                                                String queueUrl,
                                                String queueArn,
                                                String topicArn) {
        String policy = """
                {
                  "Version": "2012-10-17",
                  "Statement": [
                    {
                      "Sid": "AllowSnsPublish",
                      "Effect": "Allow",
                      "Principal": "*",
                      "Action": "SQS:SendMessage",
                      "Resource": "%s",
                      "Condition": {
                        "ArnEquals": {
                          "aws:SourceArn": "%s"
                        }
                      }
                    }
                  ]
                }
                """.formatted(queueArn, topicArn);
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
}



