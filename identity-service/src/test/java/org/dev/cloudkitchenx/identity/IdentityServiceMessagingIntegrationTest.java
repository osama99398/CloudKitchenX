package org.dev.cloudkitchenx.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import software.amazon.awssdk.services.sns.model.SubscribeRequest;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SetQueueAttributesRequest;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IdentityServiceMessagingIntegrationTest {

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
        registry.add("cloudkitchenx.messaging.aws.user-registered-topic", () -> USER_REGISTERED_TOPIC);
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
    void drainQueue() {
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

    @Test
    void shouldPublishUserRegisteredEventAfterSuccessfulRegistration() throws Exception {
        String email = "phase11-" + UUID.randomUUID() + "@example.com";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Correlation-Id", "phase11-correlation-id");

        ResponseEntity<String> registerResponse = restTemplate.postForEntity(
                "http://localhost:" + port + "/v1/auth/register",
                new HttpEntity<>(Map.of(
                        "email", email,
                        "password", "Password123!",
                        "fullName", "Phase Eleven User",
                        "role", "CUSTOMER"
                ), headers),
                String.class
        );

        assertThat(registerResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode registerBody = objectMapper.readTree(registerResponse.getBody());
        String userId = registerBody.at("/data/userId").asText();
        assertThat(registerBody.at("/data/email").asText()).isEqualTo(email.toLowerCase());

        Message message = waitForQueueMessage();
        JsonNode eventBody = objectMapper.readTree(message.body());

        assertThat(eventBody.path("userId").asText()).isEqualTo(userId);
        assertThat(eventBody.path("email").asText()).isEqualTo(email.toLowerCase());
        assertThat(eventBody.path("fullName").asText()).isEqualTo("Phase Eleven User");
        assertThat(eventBody.path("role").asText()).isEqualTo("CUSTOMER");
        assertThat(eventBody.path("correlationId").asText()).isEqualTo("phase11-correlation-id");
        assertThat(eventBody.path("occurredAt").asText()).isNotBlank();

        assertThat(message.messageAttributes()).containsKeys("eventType", "userId", "role", "correlationId");
        assertThat(message.messageAttributes().get("eventType").stringValue()).isEqualTo("USER_REGISTERED");
        assertThat(message.messageAttributes().get("userId").stringValue()).isEqualTo(userId);
        assertThat(message.messageAttributes().get("role").stringValue()).isEqualTo("CUSTOMER");
        assertThat(message.messageAttributes().get("correlationId").stringValue()).isEqualTo("phase11-correlation-id");
    }

    private Message waitForQueueMessage() throws InterruptedException {
        try (SqsClient sqsClient = sqsClient()) {
            String queueUrl = sqsClient.getQueueUrl(GetQueueUrlRequest.builder()
                            .queueName(USER_REGISTERED_QUEUE)
                            .build())
                    .queueUrl();
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(1)
                        .messageAttributeNames("All")
                        .waitTimeSeconds(2)
                        .build());
                if (!response.messages().isEmpty()) {
                    return response.messages().get(0);
                }
                Thread.sleep(200);
            }
        }
        throw new AssertionError("Timed out waiting for USER_REGISTERED message");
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



