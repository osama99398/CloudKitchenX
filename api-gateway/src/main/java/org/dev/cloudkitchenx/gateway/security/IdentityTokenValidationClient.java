package org.dev.cloudkitchenx.gateway.security;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Component
public class IdentityTokenValidationClient {

    private final WebClient webClient;

    public IdentityTokenValidationClient(GatewaySecurityProperties gatewaySecurityProperties) {
        this.webClient = WebClient.builder()
                .baseUrl(gatewaySecurityProperties.getIdentityBaseUrl())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public Mono<ValidatedPrincipal> validate(String authorizationHeader) {
        return webClient.get()
                .uri("/v1/auth/validate")
                .header(HttpHeaders.AUTHORIZATION, authorizationHeader)
                .exchangeToMono(response -> {
                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(IdentityValidateResponse.class)
                                .map(IdentityTokenValidationClient::toValidatedPrincipal);
                    }

                    if (response.statusCode() == HttpStatus.UNAUTHORIZED || response.statusCode() == HttpStatus.FORBIDDEN) {
                        return Mono.error(new GatewayAuthenticationException(HttpStatus.UNAUTHORIZED,
                                "GATEWAY_JWT_INVALID",
                                "Bearer token is invalid or expired."));
                    }

                    return Mono.error(new GatewayAuthenticationException(HttpStatus.SERVICE_UNAVAILABLE,
                            "IDENTITY_VALIDATION_UNAVAILABLE",
                            "Unable to validate bearer token through identity-service."));
                });
    }

    private static ValidatedPrincipal toValidatedPrincipal(IdentityValidateResponse response) {
        if (response == null || response.data() == null
                || response.data().userId() == null || response.data().userId().isBlank()
                || response.data().role() == null || response.data().role().isBlank()) {
            throw new GatewayAuthenticationException(HttpStatus.UNAUTHORIZED,
                    "GATEWAY_JWT_INVALID",
                    "Identity-service returned an incomplete token validation response.");
        }

        return new ValidatedPrincipal(
                response.data().userId(),
                response.data().email(),
                response.data().role()
        );
    }

    private record IdentityValidateResponse(ValidatedTokenData data) {
    }

    private record ValidatedTokenData(String userId, String email, String role, String expiresAt) {
    }

    public record ValidatedPrincipal(String userId, String email, String role) {
    }
}

