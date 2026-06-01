package org.dev.cloudkitchenx.payment.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.payment.application.PaymentApplicationService;
import org.dev.cloudkitchenx.payment.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.payment.domain.PaymentSimulationMode;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRequestedEvent;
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
public class PaymentRequestedMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(PaymentRequestedMessageConsumer.class);

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final PaymentApplicationService paymentApplicationService;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> queueUrlCache = new ConcurrentHashMap<>();

    public PaymentRequestedMessageConsumer(SqsClient sqsClient,
                                           ObjectMapper objectMapper,
                                           PaymentApplicationService paymentApplicationService,
                                           AwsMessagingProperties awsMessagingProperties) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.paymentApplicationService = paymentApplicationService;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Scheduled(fixedDelayString = "${cloudkitchenx.messaging.aws.consumer-poll-delay-ms:1000}")
    public void pollPaymentRequestsQueue() {
        String queueName = awsMessagingProperties.getPaymentRequestsQueue();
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
            PaymentRequestedEvent event = objectMapper.readValue(message.body(), PaymentRequestedEvent.class);
            paymentApplicationService.processPayment(
                    event.orderId(),
                    event.idempotencyKey(),
                    event.amount(),
                    PaymentSimulationMode.valueOf(event.simulationMode())
            );
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
            logger.info("Consumed PAYMENT_REQUESTED event from queue={} for orderId={}", queueName, event.orderId());
        } catch (Exception exception) {
            logger.warn("Failed to consume PAYMENT_REQUESTED from queue={} messageId={}: {}",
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

