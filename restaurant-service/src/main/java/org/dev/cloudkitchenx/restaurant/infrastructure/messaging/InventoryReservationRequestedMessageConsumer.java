package org.dev.cloudkitchenx.restaurant.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.restaurant.application.InventoryApplicationService;
import org.dev.cloudkitchenx.restaurant.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationRequestedEvent;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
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
public class InventoryReservationRequestedMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(InventoryReservationRequestedMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final InventoryApplicationService inventoryApplicationService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public InventoryReservationRequestedMessageConsumer(SqsClient sqsClient,
                                                        ObjectMapper objectMapper,
                                                        InventoryApplicationService inventoryApplicationService,
                                                        AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.inventoryApplicationService = inventoryApplicationService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollInventoryReservationRequestsQueue() {
        String queueName = awsMessagingProperties.getInventoryReservationRequestsQueue();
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
            InventoryReservationRequestedEvent event = objectMapper.readValue(message.body(), InventoryReservationRequestedEvent.class);
            inventoryApplicationService.reserveInventory(
                    event.orderId(),
                    event.restaurantId(),
                    event.lines().stream()
                            .map(line -> new InventoryApplicationService.InventoryReservationRequest(line.menuItemId(), line.quantity()))
                            .toList()
            );
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
            logger.info("Consumed INVENTORY_RESERVATION_REQUESTED event from queue={} for orderId={}", queueName, event.orderId());
        } catch (Exception exception) {
            logger.warn("Failed to consume INVENTORY_RESERVATION_REQUESTED from queue={} messageId={}: {}",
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

