package org.dev.cloudkitchenx.notification.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.notification.application.NotificationApplicationService;
import org.dev.cloudkitchenx.notification.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SqsException;

import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "true")
public class NotificationEventsMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(NotificationEventsMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final NotificationApplicationService notificationApplicationService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public NotificationEventsMessageConsumer(SqsClient sqsClient,
                                             ObjectMapper objectMapper,
                                             NotificationApplicationService notificationApplicationService,
                                             AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.notificationApplicationService = notificationApplicationService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollNotificationQueue() {
        String queueName = awsMessagingProperties.getNotificationQueue();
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
        } catch (SqsException | SdkClientException exception) {
            logger.debug("Skipping SQS poll for queue={} because it is not ready yet: {}", queueName, exception.getMessage());
        }
    }

    private void processMessage(String queueUrl, String queueName, Message message) {
        String eventType = message.messageAttributes().getOrDefault("eventType", null) == null
                ? ""
                : message.messageAttributes().get("eventType").stringValue();
        String correlationId = message.messageAttributes().containsKey("correlationId")
                ? message.messageAttributes().get("correlationId").stringValue()
                : CorrelationContext.current();
        try {
            CorrelationContext.set(correlationId);
            switch (eventType) {
                case "USER_REGISTERED" -> notificationApplicationService.processUserRegistered(
                        objectMapper.readValue(message.body(), UserRegisteredEvent.class));
                case "ORDER_CONFIRMED" -> notificationApplicationService.processOrderConfirmed(
                        objectMapper.readValue(message.body(), OrderConfirmedEvent.class));
                case "PAYMENT_FAILED" -> notificationApplicationService.processPaymentFailed(
                        objectMapper.readValue(message.body(), PaymentFailedEvent.class));
                case "AGENT_ASSIGNED" -> notificationApplicationService.processAgentAssigned(
                        objectMapper.readValue(message.body(), DeliveryAgentAssignedEvent.class));
                case "ORDER_DELIVERED" -> notificationApplicationService.processOrderDelivered(
                        objectMapper.readValue(message.body(), OrderDeliveredEvent.class));
                default -> logger.debug("Ignoring unsupported notification eventType={} from queue={}", eventType, queueName);
            }
            sqsClient.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
        } catch (Exception exception) {
            logger.warn("Failed to consume notification event from queue={} messageId={}: {}",
                    queueName,
                    message.messageId(),
                    exception.getMessage());
        } finally {
            CorrelationContext.clear();
        }
    }

    private String resolveQueueUrl(String queueName) {
        return sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
    }
}

