package org.dev.cloudkitchenx.gateway.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "cloudkitchenx.gateway.rate-limits")
public class GatewayRateLimitingProperties {

    private RateLimitRule auth = new RateLimitRule(10);
    private RateLimitRule orders = new RateLimitRule(30);
    private RateLimitRule defaultRule = new RateLimitRule(100);

    public RateLimitRule getAuth() {
        return auth;
    }

    public void setAuth(RateLimitRule auth) {
        this.auth = auth;
    }

    public RateLimitRule getOrders() {
        return orders;
    }

    public void setOrders(RateLimitRule orders) {
        this.orders = orders;
    }

    public RateLimitRule getDefaultRule() {
        return defaultRule;
    }

    public void setDefaultRule(RateLimitRule defaultRule) {
        this.defaultRule = defaultRule;
    }

    public static class RateLimitRule {

        private int requestsPerMinute;

        public RateLimitRule() {
        }

        public RateLimitRule(int requestsPerMinute) {
            this.requestsPerMinute = requestsPerMinute;
        }

        public int getRequestsPerMinute() {
            return requestsPerMinute;
        }

        public void setRequestsPerMinute(int requestsPerMinute) {
            this.requestsPerMinute = requestsPerMinute;
        }
    }
}

