package org.dev.cloudkitchenx.order.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.application.OrderSagaExecutionService;
import org.dev.cloudkitchenx.order.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationFailedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservedEvent;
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
public class RestaurantEventsMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(RestaurantEventsMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final OrderSagaExecutionService orderSagaExecutionService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public RestaurantEventsMessageConsumer(SqsClient sqsClient,
                                           ObjectMapper objectMapper,
                                           OrderSagaExecutionService orderSagaExecutionService,
                                           AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.orderSagaExecutionService = orderSagaExecutionService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollRestaurantEventsQueue() {
        String queueName = awsMessagingProperties.getRestaurantEventsQueue();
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
            if ("INVENTORY_RESERVED".equals(eventType)) {
                InventoryReservedEvent event = objectMapper.readValue(message.body(), InventoryReservedEvent.class);
                if (event.orderId() != null) {
                    orderSagaExecutionService.handleInventoryReserved(event.orderId(), null, event.inventoryItemId(), event.menuItemId(), event.reservedQuantity(), event.remainingQuantity(), correlationId);
                }
            } else if ("INVENTORY_RESERVATION_FAILED".equals(eventType)) {
                InventoryReservationFailedEvent event = objectMapper.readValue(message.body(), InventoryReservationFailedEvent.class);
                if (event.orderId() != null) {
                    orderSagaExecutionService.handleInventoryReservationFailed(event.orderId(), null, event.menuItemId(), event.requestedQuantity(), event.reasonCode(), correlationId);
                }
            }
            sqsClient.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
        } catch (Exception exception) {
            logger.warn("Failed to consume restaurant event from queue={} messageId={}: {}", queueName, message.messageId(), exception.getMessage());
        } finally {
            CorrelationContext.clear();
        }
    }

    private String resolveQueueUrl(String queueName) {
        return sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
    }
}

