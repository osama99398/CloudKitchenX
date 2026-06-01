package org.dev.cloudkitchenx.gateway.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "cloudkitchenx.gateway")
public class GatewaySecurityProperties {

    private String identityBaseUrl = "http://localhost:8081";
    private List<String> publicPaths = List.of(
            "/api/v1/auth/register",
            "/api/v1/auth/login"
    );

    public String getIdentityBaseUrl() {
        return identityBaseUrl;
    }

    public void setIdentityBaseUrl(String identityBaseUrl) {
        this.identityBaseUrl = identityBaseUrl;
    }

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths;
    }
}

