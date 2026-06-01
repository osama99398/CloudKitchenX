package org.dev.cloudkitchenx.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties("cloudkitchenx.messaging.aws")
public class AwsMessagingProperties {

    private boolean enabled;
    private URI endpoint;
    private String region = "us-east-1";
    private String accessKey = "test";
    private String secretKey = "test";
    private String userRegisteredTopic = "user-registered-events";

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

    public String getUserRegisteredTopic() {
        return userRegisteredTopic;
    }

    public void setUserRegisteredTopic(String userRegisteredTopic) {
        this.userRegisteredTopic = userRegisteredTopic;
    }
}

