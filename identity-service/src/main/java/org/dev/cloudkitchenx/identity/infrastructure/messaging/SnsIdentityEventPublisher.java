package org.dev.cloudkitchenx.identity.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.identity.application.IdentityEventPublisher;
import org.dev.cloudkitchenx.identity.config.AwsMessagingProperties;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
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
public class SnsIdentityEventPublisher implements IdentityEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(SnsIdentityEventPublisher.class);

    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;
    private final AwsMessagingProperties awsMessagingProperties;
    private final ConcurrentHashMap<String, String> topicArnCache = new ConcurrentHashMap<>();

    public SnsIdentityEventPublisher(SnsClient snsClient,
                                     ObjectMapper objectMapper,
                                     AwsMessagingProperties awsMessagingProperties) {
        this.snsClient = snsClient;
        this.objectMapper = objectMapper;
        this.awsMessagingProperties = awsMessagingProperties;
    }

    @Override
    public void publishUserRegistered(UserRegisteredEvent event) {
        String topicName = awsMessagingProperties.getUserRegisteredTopic();
        String topicArn = topicArnCache.computeIfAbsent(topicName, this::resolveTopicArn);
        snsClient.publish(PublishRequest.builder()
                .topicArn(topicArn)
                .message(toJson(event))
                .messageAttributes(Map.of(
                        "eventType", stringAttribute("USER_REGISTERED"),
                        "userId", stringAttribute(event.userId().toString()),
                        "role", stringAttribute(event.role().name()),
                        "correlationId", stringAttribute(event.correlationId())
                ))
                .build());

        logger.info("Published USER_REGISTERED event for userId={} topic={} correlationId={}",
                event.userId(),
                topicName,
                event.correlationId());
    }

    private String resolveTopicArn(String topicName) {
        return snsClient.createTopic(CreateTopicRequest.builder()
                        .name(topicName)
                        .build())
                .topicArn();
    }

    private String toJson(UserRegisteredEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize USER_REGISTERED event", exception);
        }
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value == null || value.isBlank() ? "n/a" : value)
                .build();
    }
}

