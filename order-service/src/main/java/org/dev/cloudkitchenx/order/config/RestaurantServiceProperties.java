package org.dev.cloudkitchenx.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "cloudkitchenx.order.restaurant")
public class RestaurantServiceProperties {

    private String baseUrl = "http://localhost:8083";

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }
}

