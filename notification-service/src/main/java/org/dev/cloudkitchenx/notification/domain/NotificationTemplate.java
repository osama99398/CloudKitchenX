package org.dev.cloudkitchenx.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record NotificationTemplate(
        UUID templateId,
        String eventType,
        NotificationChannel channel,
        String subjectTemplate,
        String bodyTemplate,
        Instant createdAt,
        Instant updatedAt
) {
}

