package org.dev.cloudkitchenx.shared.api;

import org.dev.cloudkitchenx.shared.web.CorrelationContext;

import java.time.Instant;

public record ApiResponse<T>(Instant timestamp, String correlationId, T data) {

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(Instant.now(), CorrelationContext.current(), data);
    }
}

