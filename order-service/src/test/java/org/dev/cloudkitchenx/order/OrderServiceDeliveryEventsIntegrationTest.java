package org.dev.cloudkitchenx.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.domain.OrderEventType;
import org.dev.cloudkitchenx.order.domain.OrderRepository;
import org.dev.cloudkitchenx.order.domain.OrderStatus;
import org.dev.cloudkitchenx.order.domain.OrderSummaryRepository;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.order.infrastructure.persistence.SpringDataOrderEventRepository;
import org.dev.cloudkitchenx.order.infrastructure.persistence.SpringDataOrderSummaryRepository;
import org.dev.cloudkitchenx.order.infrastructure.persistence.SpringDataPlacedOrderRepository;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDispatchedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderPickedUpEvent;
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
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.SetQueueAttributesRequest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class OrderServiceDeliveryEventsIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.8.0");
    private static final String DELIVERY_EVENTS_TOPIC = "delivery-events";
    private static final String DELIVERY_EVENTS_QUEUE = "delivery-events-queue";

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
    private OrderRepository orderRepository;

    @Autowired
    private OrderSummaryRepository orderSummaryRepository;

    @Autowired
    private SpringDataPlacedOrderRepository springDataPlacedOrderRepository;

    @Autowired
    private SpringDataOrderSummaryRepository springDataOrderSummaryRepository;

    @Autowired
    private SpringDataOrderEventRepository springDataOrderEventRepository;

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
        registry.add("cloudkitchenx.messaging.aws.delivery-events-queue", () -> DELIVERY_EVENTS_QUEUE);
        registry.add("cloudkitchenx.messaging.aws.consumer-poll-delay-ms", () -> "250");
        registry.add("cloudkitchenx.messaging.aws.consumer-max-messages", () -> "10");
    }

    @BeforeAll
    static void provisionMessagingInfrastructure() {
        try (SnsClient snsClient = snsClient(); SqsClient sqsClient = sqsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder().name(DELIVERY_EVENTS_TOPIC).build()).topicArn();
            String queueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName(DELIVERY_EVENTS_QUEUE).build()).queueUrl();
            String queueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                            .queueUrl(queueUrl)
                            .attributeNames(QueueAttributeName.QUEUE_ARN)
                            .build())
                    .attributes()
                    .get(QueueAttributeName.QUEUE_ARN);
            allowTopicToSendToQueue(sqsClient, queueUrl, queueArn, topicArn);
            snsClient.subscribe(SubscribeRequest.builder()
                    .topicArn(topicArn)
                    .protocol("sqs")
                    .endpoint(queueArn)
                    .attributes(Map.of("RawMessageDelivery", "true"))
                    .build());
        }
    }

    @BeforeEach
    void resetState() {
        springDataOrderSummaryRepository.deleteAll();
        springDataOrderEventRepository.deleteAll();
        springDataPlacedOrderRepository.deleteAll();
    }

    @Test
    void shouldConsumeDeliveryLifecycleEventsAndMarkOrderDelivered() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        orderRepository.save(new PlacedOrder(
                orderId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "delivery-phase15-" + orderId,
                OrderStatus.RESTAURANT_CONFIRMED,
                UUID.randomUUID(),
                null,
                BigDecimal.valueOf(33.40),
                List.of(new PlacedOrder.OrderLine(UUID.randomUUID(), "Burger", 2, BigDecimal.valueOf(16.70), BigDecimal.valueOf(33.40))),
                Instant.now(),
                Instant.now()
        ));

        publishEvent("AGENT_ASSIGNED", new DeliveryAgentAssignedEvent(
                assignmentId,
                orderId,
                agentId,
                "Phase Fifteen Rider",
                "+1-555-0333",
                Instant.now().plus(Duration.ofMinutes(30)),
                Instant.now(),
                "order-delivery-agent-assigned"
        ), "order-delivery-agent-assigned");
        publishEvent("ORDER_DISPATCHED", new OrderDispatchedEvent(
                assignmentId,
                orderId,
                agentId,
                Instant.now(),
                "order-delivery-dispatched"
        ), "order-delivery-dispatched");
        publishEvent("ORDER_PICKED_UP", new OrderPickedUpEvent(
                assignmentId,
                orderId,
                agentId,
                Instant.now(),
                "order-delivery-picked-up"
        ), "order-delivery-picked-up");
        publishEvent("ORDER_DELIVERED", new OrderDeliveredEvent(
                assignmentId,
                orderId,
                agentId,
                Instant.now(),
                "order-delivery-delivered"
        ), "order-delivery-delivered");

        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250)).untilAsserted(() -> {
            PlacedOrder order = orderRepository.findById(orderId).orElseThrow();
            assertThat(order.status()).isEqualTo(OrderStatus.DELIVERED);
            assertThat(orderSummaryRepository.findByOrderId(orderId)).isPresent();
            assertThat(orderSummaryRepository.findByOrderId(orderId).orElseThrow().lastEventType()).isEqualTo(OrderEventType.ORDER_DELIVERED);
        });
    }

    private void publishEvent(String eventType, Object event, String correlationId) throws Exception {
        try (SnsClient snsClient = snsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder().name(DELIVERY_EVENTS_TOPIC).build()).topicArn();
            snsClient.publish(PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(objectMapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", stringAttribute(eventType),
                            "correlationId", stringAttribute(correlationId)
                    ))
                    .build());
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


