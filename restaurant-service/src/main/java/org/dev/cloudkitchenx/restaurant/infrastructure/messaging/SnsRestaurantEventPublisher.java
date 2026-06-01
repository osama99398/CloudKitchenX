package org.dev.cloudkitchenx.restaurant.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.restaurant.application.RestaurantEventPublisher;
import org.dev.cloudkitchenx.restaurant.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationFailedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.MenuUpdatedEvent;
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
public class SnsRestaurantEventPublisher implements RestaurantEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(SnsRestaurantEventPublisher.class);

    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> topicArnCache = new ConcurrentHashMap<>();

    public SnsRestaurantEventPublisher(SnsClient snsClient,
                                       ObjectMapper objectMapper,
                                       AwsMessagingProperties awsMessagingProperties) {
        this.snsClient = snsClient;
        this.objectMapper = objectMapper;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Override
    public void publishMenuUpdated(MenuUpdatedEvent event) {
        publish("MENU_UPDATED", event, Map.of(
                "restaurantId", stringAttribute(event.restaurantId().toString()),
                "menuItemId", stringAttribute(event.menuItemId().toString()),
                "changeType", stringAttribute(event.changeType()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    @Override
    public void publishInventoryReserved(InventoryReservedEvent event) {
        publish("INVENTORY_RESERVED", event, Map.of(
                "restaurantId", stringAttribute(event.restaurantId().toString()),
                "inventoryItemId", stringAttribute(event.inventoryItemId().toString()),
                "menuItemId", stringAttribute(event.menuItemId().toString()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    @Override
    public void publishInventoryReservationFailed(InventoryReservationFailedEvent event) {
        publish("INVENTORY_RESERVATION_FAILED", event, Map.of(
                "restaurantId", stringAttribute(event.restaurantId().toString()),
                "menuItemId", stringAttribute(event.menuItemId().toString()),
                "reasonCode", stringAttribute(event.reasonCode()),
                "correlationId", stringAttribute(event.correlationId())
        ));
    }

    private void publish(String eventType, Object event, Map<String, MessageAttributeValue> attributes) {
        String topicName = awsMessagingProperties.getRestaurantEventsTopic();
        String topicArn = topicArnCache.computeIfAbsent(topicName, this::resolveTopicArn);
        Map<String, MessageAttributeValue> messageAttributes = new java.util.LinkedHashMap<>();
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
            throw new IllegalStateException("Failed to serialize restaurant event", exception);
        }
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value == null || value.isBlank() ? "n/a" : value)
                .build();
    }
}

