package org.dev.cloudkitchenx.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "cloudkitchenx.messaging.aws")
public class AwsMessagingProperties {

    private boolean enabled;
    private URI endpoint;
    private String region = "us-east-1";
    private String accessKey = "test";
    private String secretKey = "test";
    private String paymentRequestsTopic = "payment-requests";
    private String paymentRefundRequestsTopic = "payment-refund-requests";
    private String inventoryReservationRequestsTopic = "inventory-reservation-requests";
    private String orderEventsTopic = "order-events";
    private String paymentEventsQueue = "payment-events-queue";
    private String restaurantEventsQueue = "restaurant-events-queue";
    private String deliveryEventsQueue = "delivery-events-queue";
    private int consumerPollDelayMs = 1000;
    private int consumerMaxMessages = 10;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public URI getEndpoint() { return endpoint; }
    public void setEndpoint(URI endpoint) { this.endpoint = endpoint; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getAccessKey() { return accessKey; }
    public void setAccessKey(String accessKey) { this.accessKey = accessKey; }
    public String getSecretKey() { return secretKey; }
    public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
    public String getPaymentRequestsTopic() { return paymentRequestsTopic; }
    public void setPaymentRequestsTopic(String paymentRequestsTopic) { this.paymentRequestsTopic = paymentRequestsTopic; }
    public String getPaymentRefundRequestsTopic() { return paymentRefundRequestsTopic; }
    public void setPaymentRefundRequestsTopic(String paymentRefundRequestsTopic) { this.paymentRefundRequestsTopic = paymentRefundRequestsTopic; }
    public String getInventoryReservationRequestsTopic() { return inventoryReservationRequestsTopic; }
    public void setInventoryReservationRequestsTopic(String inventoryReservationRequestsTopic) { this.inventoryReservationRequestsTopic = inventoryReservationRequestsTopic; }
    public String getOrderEventsTopic() { return orderEventsTopic; }
    public void setOrderEventsTopic(String orderEventsTopic) { this.orderEventsTopic = orderEventsTopic; }
    public String getPaymentEventsQueue() { return paymentEventsQueue; }
    public void setPaymentEventsQueue(String paymentEventsQueue) { this.paymentEventsQueue = paymentEventsQueue; }
    public String getRestaurantEventsQueue() { return restaurantEventsQueue; }
    public void setRestaurantEventsQueue(String restaurantEventsQueue) { this.restaurantEventsQueue = restaurantEventsQueue; }
    public String getDeliveryEventsQueue() { return deliveryEventsQueue; }
    public void setDeliveryEventsQueue(String deliveryEventsQueue) { this.deliveryEventsQueue = deliveryEventsQueue; }
    public int getConsumerPollDelayMs() { return consumerPollDelayMs; }
    public void setConsumerPollDelayMs(int consumerPollDelayMs) { this.consumerPollDelayMs = consumerPollDelayMs; }
    public int getConsumerMaxMessages() { return consumerMaxMessages; }
    public void setConsumerMaxMessages(int consumerMaxMessages) { this.consumerMaxMessages = consumerMaxMessages; }
}

