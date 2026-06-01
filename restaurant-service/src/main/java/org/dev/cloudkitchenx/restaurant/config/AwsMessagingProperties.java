package org.dev.cloudkitchenx.restaurant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "cloudkitchenx.messaging.aws")
public class AwsMessagingProperties {

    private boolean enabled;
    private URI endpoint;
    private String region = "us-east-1";
    private String accessKey = "test";
    private String secretKey = "test";
    private String restaurantEventsTopic = "restaurant-events";
    private String inventoryReservationRequestsQueue = "inventory-reservation-requests-queue";
    private int consumerPollDelayMs = 1000;
    private int consumerMaxMessages = 10;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public URI getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(URI endpoint) {
        this.endpoint = endpoint;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getRestaurantEventsTopic() {
        return restaurantEventsTopic;
    }

    public void setRestaurantEventsTopic(String restaurantEventsTopic) {
        this.restaurantEventsTopic = restaurantEventsTopic;
    }

    public String getInventoryReservationRequestsQueue() {
        return inventoryReservationRequestsQueue;
    }

    public void setInventoryReservationRequestsQueue(String inventoryReservationRequestsQueue) {
        this.inventoryReservationRequestsQueue = inventoryReservationRequestsQueue;
    }

    public int getConsumerPollDelayMs() {
        return consumerPollDelayMs;
    }

    public void setConsumerPollDelayMs(int consumerPollDelayMs) {
        this.consumerPollDelayMs = consumerPollDelayMs;
    }

    public int getConsumerMaxMessages() {
        return consumerMaxMessages;
    }

    public void setConsumerMaxMessages(int consumerMaxMessages) {
        this.consumerMaxMessages = consumerMaxMessages;
    }
}

