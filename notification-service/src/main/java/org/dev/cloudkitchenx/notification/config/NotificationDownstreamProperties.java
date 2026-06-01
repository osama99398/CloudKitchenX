package org.dev.cloudkitchenx.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.UUID;

@ConfigurationProperties(prefix = "cloudkitchenx.notification")
public class NotificationDownstreamProperties {

    private String userServiceBaseUrl = "http://localhost:8082";
    private String orderServiceBaseUrl = "http://localhost:8084";
    private UUID internalUserId = UUID.fromString("00000000-0000-0000-0000-000000000001");

    public String getUserServiceBaseUrl() {
        return userServiceBaseUrl;
    }

    public void setUserServiceBaseUrl(String userServiceBaseUrl) {
        this.userServiceBaseUrl = userServiceBaseUrl;
    }

    public String getOrderServiceBaseUrl() {
        return orderServiceBaseUrl;
    }

    public void setOrderServiceBaseUrl(String orderServiceBaseUrl) {
        this.orderServiceBaseUrl = orderServiceBaseUrl;
    }

    public UUID getInternalUserId() {
        return internalUserId;
    }

    public void setInternalUserId(UUID internalUserId) {
        this.internalUserId = internalUserId;
    }
}

