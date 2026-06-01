package org.dev.cloudkitchenx.gateway.ratelimit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.gateway.security.JwtGatewayFilter;
import org.dev.cloudkitchenx.gateway.web.CorrelationIdGatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class GatewayRateLimitingFilter implements GlobalFilter, Ordered {

    private static final long WINDOW_SECONDS = 60;
    private static final String LIMIT_HEADER = "X-RateLimit-Limit";
    private static final String REMAINING_HEADER = "X-RateLimit-Remaining";
    private static final String RETRY_AFTER_HEADER = "Retry-After";
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RATE_LIMIT_SCRIPT = RedisScript.of(
            "local current = redis.call('INCR', KEYS[1]) "
                    + "if current == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end "
                    + "local ttl = redis.call('TTL', KEYS[1]) "
                    + "return {current, ttl}",
            List.class
    );

    private final ReactiveStringRedisTemplate redisTemplate;
    private final GatewayRateLimitingProperties properties;
    private final ObjectMapper objectMapper;

    public GatewayRateLimitingFilter(ReactiveStringRedisTemplate redisTemplate,
                                     GatewayRateLimitingProperties properties,
                                     ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (shouldBypass(exchange)) {
            return chain.filter(exchange);
        }

        RateLimitPolicy policy = resolvePolicy(exchange.getRequest().getURI().getPath());
        String key = resolveSubjectKey(exchange, policy);

        return evaluate(policy, key)
                .flatMap(decision -> {
                    applyHeaders(exchange.getResponse().getHeaders(), policy.requestsPerMinute(), decision.remaining(), decision.retryAfterSeconds());
                    if (decision.allowed()) {
                        return chain.filter(exchange);
                    }
                    return writeError(exchange,
                            HttpStatus.TOO_MANY_REQUESTS,
                            "GATEWAY_RATE_LIMIT_EXCEEDED",
                            "Too many requests for this route. Please retry later.");
                })
                .onErrorResume(exception -> writeError(exchange,
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "GATEWAY_RATE_LIMITING_UNAVAILABLE",
                        "Gateway rate limiting is temporarily unavailable."));
    }

    private Mono<RateLimitDecision> evaluate(RateLimitPolicy policy, String key) {
        return redisTemplate.execute(
                        RATE_LIMIT_SCRIPT,
                        Collections.singletonList(redisKey(policy.ruleName(), key)),
                        String.valueOf(WINDOW_SECONDS)
                )
                .next()
                .switchIfEmpty(Mono.error(new IllegalStateException("Redis rate limit script returned no result")))
                .map(this::toScriptResult)
                .map(result -> new RateLimitDecision(
                        result.requestCount() <= policy.requestsPerMinute(),
                        Math.max(policy.requestsPerMinute() - result.requestCount(), 0),
                        result.retryAfterSeconds()
                ));
    }

    private ScriptResult toScriptResult(List<?> values) {
        if (values == null || values.size() < 2) {
            throw new IllegalStateException("Redis rate limit script returned an invalid result");
        }
        long requestCount = toLong(values.get(0));
        long retryAfterSeconds = Math.max(toLong(values.get(1)), 0);
        return new ScriptResult(requestCount, retryAfterSeconds == 0 ? WINDOW_SECONDS : retryAfterSeconds);
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value));
    }

    private RateLimitPolicy resolvePolicy(String path) {
        if (path.startsWith("/api/v1/auth/")) {
            return new RateLimitPolicy("auth", properties.getAuth().getRequestsPerMinute(), SubjectType.IP_ADDRESS);
        }
        if (path.startsWith("/api/v1/orders/")) {
            return new RateLimitPolicy("orders", properties.getOrders().getRequestsPerMinute(), SubjectType.USER_ID);
        }
        return new RateLimitPolicy("default", properties.getDefaultRule().getRequestsPerMinute(), SubjectType.USER_ID);
    }

    private String resolveSubjectKey(ServerWebExchange exchange, RateLimitPolicy policy) {
        if (policy.subjectType() == SubjectType.IP_ADDRESS) {
            return ipAddress(exchange);
        }

        String userId = exchange.getRequest().getHeaders().getFirst(JwtGatewayFilter.USER_ID_HEADER);
        if (userId != null && !userId.isBlank()) {
            return userId;
        }
        return ipAddress(exchange);
    }

    private String ipAddress(ServerWebExchange exchange) {
        String forwardedFor = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return Optional.ofNullable(exchange.getRequest().getRemoteAddress())
                .map(address -> address.getAddress().getHostAddress())
                .filter(value -> !value.isBlank())
                .orElse("unknown");
    }

    private boolean shouldBypass(ServerWebExchange exchange) {
        if (HttpMethod.OPTIONS.equals(exchange.getRequest().getMethod())) {
            return true;
        }
        String path = exchange.getRequest().getURI().getPath();
        return path.equals("/actuator") || path.startsWith("/actuator/");
    }

    private String redisKey(String ruleName, String subjectKey) {
        return "gateway:rate-limit:" + ruleName + ":" + subjectKey;
    }

    private void applyHeaders(HttpHeaders headers, int limit, long remaining, long retryAfterSeconds) {
        headers.set(LIMIT_HEADER, String.valueOf(limit));
        headers.set(REMAINING_HEADER, String.valueOf(remaining));
        headers.set(RETRY_AFTER_HEADER, String.valueOf(retryAfterSeconds));
    }

    private Mono<Void> writeError(ServerWebExchange exchange,
                                  HttpStatus status,
                                  String code,
                                  String message) {
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set(CorrelationIdGatewayFilter.HEADER_NAME, correlationId(exchange));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("code", code);
        body.put("path", exchange.getRequest().getURI().getPath());
        body.put("correlationId", correlationId(exchange));

        byte[] payload = toPayload(body);
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(payload);
        return exchange.getResponse().writeWith(Mono.just(buffer));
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
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    private record RateLimitPolicy(String ruleName, int requestsPerMinute, SubjectType subjectType) {
    }

    private record ScriptResult(long requestCount, long retryAfterSeconds) {
    }

    private record RateLimitDecision(boolean allowed, long remaining, long retryAfterSeconds) {
    }

    private enum SubjectType {
        IP_ADDRESS,
        USER_ID
    }
}


