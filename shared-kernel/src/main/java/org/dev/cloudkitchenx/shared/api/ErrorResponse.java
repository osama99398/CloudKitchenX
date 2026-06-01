package org.dev.cloudkitchenx.shared.api;

import java.time.Instant;

public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String code,
        String path,
        String correlationId
) {
}

