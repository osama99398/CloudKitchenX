package org.dev.cloudkitchenx.payment.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.payment.application.PaymentEventPublisher;
import org.dev.cloudkitchenx.payment.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.payment.PaymentCompletedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.CreateTopicRequest;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "true")
public class SnsPaymentEventPublisher implements PaymentEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(SnsPaymentEventPublisher.class);

    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> topicArnCache = new ConcurrentHashMap<>();

    public SnsPaymentEventPublisher(SnsClient snsClient,
                                    ObjectMapper objectMapper,
                                    AwsMessagingProperties awsMessagingProperties) {
        this.snsClient = snsClient;
        this.objectMapper = objectMapper;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Override
    public void publishPaymentCompleted(PaymentCompletedEvent event) {
        publish("PAYMENT_COMPLETED", event, Map.of(
                "orderId", stringAttribute(event.orderId().toString()),
                "paymentId", stringAttribute(event.paymentId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    @Override
    public void publishPaymentFailed(PaymentFailedEvent event) {
        publish("PAYMENT_FAILED", event, Map.of(
                "orderId", stringAttribute(event.orderId().toString()),
                "paymentId", stringAttribute(event.paymentId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    @Override
    public void publishPaymentRefunded(PaymentRefundedEvent event) {
        publish("PAYMENT_REFUNDED", event, Map.of(
                "orderId", stringAttribute(event.orderId().toString()),
                "paymentId", stringAttribute(event.paymentId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    private void publish(String eventType, Object event, Map<String, MessageAttributeValue> attributes) {
        String topicName = awsMessagingProperties.getPaymentEventsTopic();
        String topicArn = topicArnCache.computeIfAbsent(topicName, this::resolveTopicArn);
        java.util.LinkedHashMap<String, MessageAttributeValue> messageAttributes = new java.util.LinkedHashMap<>();
        messageAttributes.put("eventType", stringAttribute(eventType));
        messageAttributes.putAll(attributes);

        snsClient.publish(PublishRequest.builder()
                .topicArn(topicArn)
                .message(toJson(event))
                .messageAttributes(messageAttributes)
                .build());

        logger.info("Published {} event to topic={}", eventType, topicName);
    }

    private String resolveTopicArn(String topicName) {
        return snsClient.createTopic(CreateTopicRequest.builder()
                        .name(topicName)
                        .build())
                .topicArn();
    }

    private String toJson(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize payment event", exception);
        }
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value == null || value.isBlank() ? "n/a" : value)
                .build();
    }
}

