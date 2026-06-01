package org.dev.cloudkitchenx.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.dev.cloudkitchenx.user.infrastructure.persistence.SpringDataUserProfileRepository;
import org.junit.jupiter.api.BeforeAll;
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
import org.springframework.http.ResponseEntity;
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
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SetQueueAttributesRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserServiceMessagingIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.8.0");
    private static final String USER_REGISTERED_TOPIC = "user-registered-events";
    private static final String USER_REGISTERED_QUEUE = "user-registered-events-queue";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(POSTGRES_IMAGE)
            .withDatabaseName("cloudkitchenx")
            .withUsername("cloudkitchenx")
            .withPassword("cloudkitchenx_dev");

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(LOCALSTACK_IMAGE)
            .withServices(LocalStackContainer.Service.SNS, LocalStackContainer.Service.SQS);

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpringDataUserProfileRepository userProfileRepository;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("cloudkitchenx.messaging.aws.enabled", () -> "true");
        registry.add("cloudkitchenx.messaging.aws.endpoint", () -> LOCALSTACK.getEndpointOverride(LocalStackContainer.Service.SQS).toString());
        registry.add("cloudkitchenx.messaging.aws.region", LOCALSTACK::getRegion);
        registry.add("cloudkitchenx.messaging.aws.access-key", LOCALSTACK::getAccessKey);
        registry.add("cloudkitchenx.messaging.aws.secret-key", LOCALSTACK::getSecretKey);
        registry.add("cloudkitchenx.messaging.aws.user-registered-queue", () -> USER_REGISTERED_QUEUE);
        registry.add("cloudkitchenx.messaging.aws.consumer-poll-delay-ms", () -> "200");
    }

    @BeforeAll
    static void provisionMessagingInfrastructure() {
        try (SnsClient snsClient = snsClient(); SqsClient sqsClient = sqsClient()) {
            String topicArn = snsClient.createTopic(CreateTopicRequest.builder()
                    .name(USER_REGISTERED_TOPIC)
                    .build()).topicArn();
            String queueUrl = sqsClient.createQueue(CreateQueueRequest.builder()
                    .queueName(USER_REGISTERED_QUEUE)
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
        userProfileRepository.deleteAll();
        drainQueue();
    }

    @Test
    void shouldProvisionUserProfileFromUserRegisteredEvent() throws Exception {
        UUID userId = UUID.randomUUID();
        UserRegisteredEvent event = new UserRegisteredEvent(
                userId,
                "phase12-" + userId + "@example.com",
                "Phase Twelve User",
                PlatformRole.CUSTOMER,
                Instant.parse("2026-05-30T12:00:00Z"),
                "phase12-correlation-id"
        );

        publishUserRegistered(event);
        waitForProvisionedProfile(userId);

        ResponseEntity<String> response = restTemplate.exchange(
                "http://localhost:" + port + "/v1/users/" + userId,
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(userId, PlatformRole.CUSTOMER)),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode responseBody = objectMapper.readTree(response.getBody());
        assertThat(responseBody.at("/data/email").asText()).isEqualTo(event.email());
        assertThat(responseBody.at("/data/fullName").asText()).isEqualTo(event.fullName());
        assertThat(responseBody.at("/data/role").asText()).isEqualTo("CUSTOMER");
        assertThat(responseBody.at("/data/addresses").isArray()).isTrue();
        assertThat(responseBody.at("/data/addresses").size()).isZero();
    }

    private void publishUserRegistered(UserRegisteredEvent event) throws Exception {
        try (SnsClient snsClient = snsClient()) {
            snsClient.publish(PublishRequest.builder()
                    .topicArn(snsClient.createTopic(CreateTopicRequest.builder().name(USER_REGISTERED_TOPIC).build()).topicArn())
                    .message(objectMapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", software.amazon.awssdk.services.sns.model.MessageAttributeValue.builder().dataType("String").stringValue("USER_REGISTERED").build(),
                            "correlationId", software.amazon.awssdk.services.sns.model.MessageAttributeValue.builder().dataType("String").stringValue(event.correlationId()).build()
                    ))
                    .build());
        }
    }

    private void waitForProvisionedProfile(UUID userId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            if (userProfileRepository.findById(userId).isPresent()) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Timed out waiting for user profile provisioning");
    }

    private void drainQueue() {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder()
                            .queueName(USER_REGISTERED_QUEUE)
                            .build())
                    .queueUrl();
            for (int attempt = 0; attempt < 5; attempt++) {
                var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(10)
                        .waitTimeSeconds(1)
                        .build());
                if (response.messages().isEmpty()) {
                    return;
                }
                response.messages().forEach(message -> sqsClient.deleteMessage(builder -> builder
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())));
            }
        }
    }

    private HttpHeaders forwardedHeaders(UUID forwardedUserId, PlatformRole role) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-User-Id", forwardedUserId.toString());
        headers.set("X-User-Role", role.name());
        headers.set("X-Correlation-Id", "phase12-http-correlation-id");
        return headers;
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


