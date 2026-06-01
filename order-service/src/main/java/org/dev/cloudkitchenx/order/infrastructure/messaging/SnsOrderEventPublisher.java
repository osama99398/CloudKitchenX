package org.dev.cloudkitchenx.order.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.application.OrderEventPublisher;
import org.dev.cloudkitchenx.order.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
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
public class SnsOrderEventPublisher implements OrderEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(SnsOrderEventPublisher.class);

    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> topicArnCache = new ConcurrentHashMap<>();

    public SnsOrderEventPublisher(SnsClient snsClient,
                                  ObjectMapper objectMapper,
                                  AwsMessagingProperties awsMessagingProperties) {
        this.snsClient = snsClient;
        this.objectMapper = objectMapper;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Override
    public void publishOrderConfirmed(OrderConfirmedEvent event) {
        String topicName = awsMessagingProperties.getOrderEventsTopic();
        String topicArn = topicArnCache.computeIfAbsent(topicName, this::resolveTopicArn);
        snsClient.publish(PublishRequest.builder()
                .topicArn(topicArn)
                .message(toJson(event))
                .messageAttributes(Map.of(
                        "eventType", stringAttribute("ORDER_CONFIRMED"),
                        "orderId", stringAttribute(event.orderId().toString()),
                        "correlationId", stringAttribute(event.correlationId())
                ))
                .build());
        logger.info("Published ORDER_CONFIRMED event to topic={}", topicName);
    }

    private String resolveTopicArn(String topicName) {
        return snsClient.createTopic(CreateTopicRequest.builder().name(topicName).build()).topicArn();
    }

    private String toJson(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize order event", exception);
        }
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value == null || value.isBlank() ? "n/a" : value)
                .build();
    }
}

