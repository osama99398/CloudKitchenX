package org.dev.cloudkitchenx.gateway.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.gateway.web.CorrelationIdGatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class JwtGatewayFilter implements GlobalFilter, Ordered {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String USER_ROLE_HEADER = "X-User-Role";

    private final IdentityTokenValidationClient identityTokenValidationClient;
    private final GatewaySecurityProperties gatewaySecurityProperties;
    private final ObjectMapper objectMapper;

    public JwtGatewayFilter(IdentityTokenValidationClient identityTokenValidationClient,
                            GatewaySecurityProperties gatewaySecurityProperties,
                            ObjectMapper objectMapper) {
        this.identityTokenValidationClient = identityTokenValidationClient;
        this.gatewaySecurityProperties = gatewaySecurityProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (shouldBypass(exchange)) {
            return chain.filter(exchange);
        }

        String authorizationHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return writeError(exchange,
                    new GatewayAuthenticationException(HttpStatus.UNAUTHORIZED,
                            "GATEWAY_AUTHORIZATION_HEADER_INVALID",
                            "Authorization header must use the Bearer scheme."));
        }

        return identityTokenValidationClient.validate(authorizationHeader)
                .flatMap(validatedPrincipal -> chain.filter(mutateExchange(exchange, validatedPrincipal)))
                .onErrorResume(GatewayAuthenticationException.class, exception -> writeError(exchange, exception));
    }

    private boolean shouldBypass(ServerWebExchange exchange) {
        if (HttpMethod.OPTIONS.equals(exchange.getRequest().getMethod())) {
            return true;
        }

        String path = exchange.getRequest().getURI().getPath();
        if ("/actuator".equals(path) || path.startsWith("/actuator/")) {
            return true;
        }

        List<String> publicPaths = gatewaySecurityProperties.getPublicPaths();
        return publicPaths != null && publicPaths.stream().anyMatch(path::equals);
    }

    private ServerWebExchange mutateExchange(ServerWebExchange exchange,
                                             IdentityTokenValidationClient.ValidatedPrincipal validatedPrincipal) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(USER_ID_HEADER);
                    headers.remove(USER_ROLE_HEADER);
                    headers.set(USER_ID_HEADER, validatedPrincipal.userId());
                    headers.set(USER_ROLE_HEADER, validatedPrincipal.role());
                })
                .build();

        return exchange.mutate().request(request).build();
    }

    private Mono<Void> writeError(ServerWebExchange exchange, GatewayAuthenticationException exception) {
        exchange.getResponse().setStatusCode(exception.getStatus());
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set(CorrelationIdGatewayFilter.HEADER_NAME, correlationId(exchange));

        byte[] payload = toPayload(errorResponse(exchange, exception));
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(payload);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    private Map<String, Object> errorResponse(ServerWebExchange exchange, GatewayAuthenticationException exception) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("timestamp", Instant.now().toString());
        response.put("status", exception.getStatus().value());
        response.put("error", exception.getStatus().getReasonPhrase());
        response.put("message", exception.getMessage());
        response.put("code", exception.getCode());
        response.put("path", exchange.getRequest().getURI().getPath());
        response.put("correlationId", correlationId(exchange));
        return response;
    }

    private byte[] toPayload(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException exception) {
            return ("{\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"Failed to serialize gateway error response.\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
    }

    private String correlationId(ServerWebExchange exchange) {
        String responseCorrelationId = exchange.getResponse().getHeaders().getFirst(CorrelationIdGatewayFilter.HEADER_NAME);
        if (responseCorrelationId != null && !responseCorrelationId.isBlank()) {
            return responseCorrelationId;
        }

        String requestCorrelationId = exchange.getRequest().getHeaders().getFirst(CorrelationIdGatewayFilter.HEADER_NAME);
        return requestCorrelationId == null ? "n/a" : requestCorrelationId;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}

