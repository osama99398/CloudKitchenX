package org.dev.cloudkitchenx.order.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.application.OrderSagaExecutionService;
import org.dev.cloudkitchenx.order.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.payment.PaymentCompletedEvent;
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
public class PaymentEventsMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(PaymentEventsMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final OrderSagaExecutionService orderSagaExecutionService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public PaymentEventsMessageConsumer(SqsClient sqsClient,
                                        ObjectMapper objectMapper,
                                        OrderSagaExecutionService orderSagaExecutionService,
                                        AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.orderSagaExecutionService = orderSagaExecutionService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollPaymentEventsQueue() {
        String queueName = awsMessagingProperties.getPaymentEventsQueue();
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
            if ("PAYMENT_COMPLETED".equals(eventType)) {
                PaymentCompletedEvent event = objectMapper.readValue(message.body(), PaymentCompletedEvent.class);
                orderSagaExecutionService.handlePaymentCompleted(event.orderId(), event.paymentId(), event.attemptCount(), event.externalReference(), correlationId);
            } else if ("PAYMENT_FAILED".equals(eventType)) {
                PaymentFailedEvent event = objectMapper.readValue(message.body(), PaymentFailedEvent.class);
                orderSagaExecutionService.handlePaymentFailed(event.orderId(), event.paymentId(), event.reasonCode(), event.attemptCount(), correlationId);
            }
            sqsClient.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
        } catch (Exception exception) {
            logger.warn("Failed to consume payment event from queue={} messageId={}: {}", queueName, message.messageId(), exception.getMessage());
        } finally {
            CorrelationContext.clear();
        }
    }

    private String resolveQueueUrl(String queueName) {
        return sqsClient.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
    }
}

