package org.dev.cloudkitchenx.order.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.application.OrderRequestPublisher;
import org.dev.cloudkitchenx.order.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRequestedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundRequestedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationRequestedEvent;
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
public class SnsOrderRequestPublisher implements OrderRequestPublisher {

    private static final Logger logger = LoggerFactory.getLogger(SnsOrderRequestPublisher.class);

    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> topicArnCache = new ConcurrentHashMap<>();

    public SnsOrderRequestPublisher(SnsClient snsClient,
                                    ObjectMapper objectMapper,
                                    AwsMessagingProperties awsMessagingProperties) {
        this.snsClient = snsClient;
        this.objectMapper = objectMapper;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Override
    public void publishPaymentRequested(PaymentRequestedEvent event) {
        publish(awsMessagingProperties.getPaymentRequestsTopic(), "PAYMENT_REQUESTED", event, Map.of(
                "orderId", stringAttribute(event.orderId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    @Override
    public void publishPaymentRefundRequested(PaymentRefundRequestedEvent event) {
        publish(awsMessagingProperties.getPaymentRefundRequestsTopic(), "PAYMENT_REFUND_REQUESTED", event, Map.of(
                "orderId", stringAttribute(event.orderId().toString()),
                "paymentId", stringAttribute(event.paymentId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    @Override
    public void publishInventoryReservationRequested(InventoryReservationRequestedEvent event) {
        publish(awsMessagingProperties.getInventoryReservationRequestsTopic(), "INVENTORY_RESERVATION_REQUESTED", event, Map.of(
                "orderId", stringAttribute(event.orderId().toString()),
                "restaurantId", stringAttribute(event.restaurantId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    private void publish(String topicName, String eventType, Object event, Map<String, MessageAttributeValue> attributes) {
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
        return snsClient.createTopic(CreateTopicRequest.builder().name(topicName).build()).topicArn();
    }

    private String toJson(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize order request event", exception);
        }
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder().dataType("String").stringValue(value == null || value.isBlank() ? "n/a" : value).build();
    }
}

