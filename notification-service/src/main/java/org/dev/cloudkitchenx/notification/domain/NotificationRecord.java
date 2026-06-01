package org.dev.cloudkitchenx.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record NotificationRecord(
        UUID notificationId,
        UUID userId,
        NotificationChannel channel,
        String eventType,
        NotificationStatus status,
        String recipient,
        String subject,
        String body,
        String sourceEventKey,
        String correlationId,
        String lastError,
        Instant sentAt,
        Instant createdAt,
        Instant updatedAt
) {
}

