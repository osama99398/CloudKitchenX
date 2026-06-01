package org.dev.cloudkitchenx.user.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.dev.cloudkitchenx.user.application.UserProfileProvisioningService;
import org.dev.cloudkitchenx.user.config.AwsMessagingProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SqsException;

import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "true")
public class UserRegisteredMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(UserRegisteredMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final UserProfileProvisioningService userProfileProvisioningService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public UserRegisteredMessageConsumer(SqsClient sqsClient,
                                         ObjectMapper objectMapper,
                                         UserProfileProvisioningService userProfileProvisioningService,
                                         AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.userProfileProvisioningService = userProfileProvisioningService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollUserRegisteredQueue() {
        String queueName = awsMessagingProperties.getUserRegisteredQueue();
        try {
            String queueUrl = queueUrlCache.computeIfAbsent(queueName, this::resolveQueueUrl);
            var response = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .maxNumberOfMessages(awsMessagingProperties.getConsumerMaxMessages())
                    .messageAttributeNames("All")
                    .waitTimeSeconds(1)
                    .build());

            for (Message message : response.messages()) {
                processMessage(queueUrl, queueName, message);
            }
        } catch (SqsException exception) {
            logger.debug("Skipping SQS poll for queue={} because it is not ready yet: {}", queueName, exception.getMessage());
        }
    }

    private void processMessage(String queueUrl, String queueName, Message message) {
        String correlationId = message.messageAttributes().containsKey("correlationId")
                ? message.messageAttributes().get("correlationId").stringValue()
                : CorrelationContext.current();
        try {
            CorrelationContext.set(correlationId);
            UserRegisteredEvent event = objectMapper.readValue(message.body(), UserRegisteredEvent.class);
            userProfileProvisioningService.provisionProfile(event);
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
            logger.info("Consumed USER_REGISTERED event from queue={} for userId={}", queueName, event.userId());
        } catch (Exception exception) {
            logger.warn("Failed to consume USER_REGISTERED from queue={} messageId={}: {}",
                    queueName,
                    message.messageId(),
                    exception.getMessage());
        } finally {
            CorrelationContext.clear();
        }
    }

    private String resolveQueueUrl(String queueName) {
        return sqsClient.getQueueUrl(GetQueueUrlRequest.builder()
                        .queueName(queueName)
                        .build())
                .queueUrl();
    }
}

