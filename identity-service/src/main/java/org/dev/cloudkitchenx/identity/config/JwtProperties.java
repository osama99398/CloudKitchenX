package org.dev.cloudkitchenx.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "cloudkitchenx.jwt")
public record JwtProperties(String secret, int expiryHours) {
}

