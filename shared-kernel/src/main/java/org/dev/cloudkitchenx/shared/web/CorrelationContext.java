package org.dev.cloudkitchenx.shared.web;

import org.slf4j.MDC;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class CorrelationContext {

    public static final String HEADER_NAME = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String TRACE_ID_MDC_KEY = "traceId";

    private CorrelationContext() {
    }

    public static String getOrCreate(String incomingCorrelationId) {
        return resolveIncomingCorrelationId(incomingCorrelationId, null);
    }

    public static String resolveIncomingCorrelationId(String incomingCorrelationId, String incomingTraceParent) {
        String correlationId = Optional.ofNullable(incomingCorrelationId)
                .filter(value -> !value.isBlank())
                .orElseGet(() -> Optional.ofNullable(extractTraceId(incomingTraceParent))
                        .orElseGet(() -> UUID.randomUUID().toString()));
        set(correlationId);
        return correlationId;
    }

    public static void set(String correlationId) {
        if (correlationId == null || correlationId.isBlank()) {
            MDC.remove(MDC_KEY);
            return;
        }
        MDC.put(MDC_KEY, correlationId);
    }

    public static void setTraceId(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            MDC.remove(TRACE_ID_MDC_KEY);
            return;
        }
        MDC.put(TRACE_ID_MDC_KEY, traceId);
    }

    public static String current() {
        return Optional.ofNullable(MDC.get(MDC_KEY)).orElse("n/a");
    }

    public static void clear() {
        MDC.remove(MDC_KEY);
        MDC.remove(TRACE_ID_MDC_KEY);
    }

    public static String extractTraceId(String traceParent) {
        if (traceParent == null || traceParent.isBlank()) {
            return null;
        }

        String[] parts = traceParent.trim().split("-");
        if (parts.length != 4) {
            return null;
        }

        String traceId = parts[1].toLowerCase(Locale.ROOT);
        if (!traceId.matches("[0-9a-f]{32}") || "00000000000000000000000000000000".equals(traceId)) {
            return null;
        }
        return traceId;
    }
}

