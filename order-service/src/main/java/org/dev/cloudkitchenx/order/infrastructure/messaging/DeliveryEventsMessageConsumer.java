package org.dev.cloudkitchenx.order.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.application.OrderSagaExecutionService;
import org.dev.cloudkitchenx.order.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDispatchedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderPickedUpEvent;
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
public class DeliveryEventsMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(DeliveryEventsMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final OrderSagaExecutionService orderSagaExecutionService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public DeliveryEventsMessageConsumer(SqsClient sqsClient,
                                         ObjectMapper objectMapper,
                                         OrderSagaExecutionService orderSagaExecutionService,
                                         AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.orderSagaExecutionService = orderSagaExecutionService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollDeliveryEventsQueue() {
        String queueName = awsMessagingProperties.getDeliveryEventsQueue();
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
                case "AGENT_ASSIGNED" -> {
                    DeliveryAgentAssignedEvent event = objectMapper.readValue(message.body(), DeliveryAgentAssignedEvent.class);
                    orderSagaExecutionService.handleDeliveryAgentAssigned(event.orderId(), event.assignmentId(), event.agentId(), event.agentName(), correlationId);
                }
                case "ORDER_DISPATCHED" -> {
                    OrderDispatchedEvent event = objectMapper.readValue(message.body(), OrderDispatchedEvent.class);
                    orderSagaExecutionService.handleOrderDispatched(event.orderId(), event.assignmentId(), event.agentId(), correlationId);
                }
                case "ORDER_PICKED_UP" -> {
                    OrderPickedUpEvent event = objectMapper.readValue(message.body(), OrderPickedUpEvent.class);
                    orderSagaExecutionService.handleOrderPickedUp(event.orderId(), event.assignmentId(), event.agentId(), correlationId);
                }
                case "ORDER_DELIVERED" -> {
                    OrderDeliveredEvent event = objectMapper.readValue(message.body(), OrderDeliveredEvent.class);
                    orderSagaExecutionService.handleOrderDelivered(event.orderId(), event.assignmentId(), event.agentId(), correlationId);
                }
                default -> logger.debug("Ignoring unsupported delivery eventType={} from queue={}", eventType, queueName);
            }
            sqsClient.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
        } catch (Exception exception) {
            logger.warn("Failed to consume delivery event from queue={} messageId={}: {}", queueName, message.messageId(), exception.getMessage());
        } finally {
            CorrelationContext.clear();
        }
    }

    private String resolveQueueUrl(String queueName) {
        return sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
    }
}


