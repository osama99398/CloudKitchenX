package org.dev.cloudkitchenx.notification.api;

import org.dev.cloudkitchenx.notification.application.NotificationApplicationService;
import org.dev.cloudkitchenx.notification.domain.NotificationRecord;
import org.dev.cloudkitchenx.notification.security.NotificationAccessGuard;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/notifications")
public class NotificationController {

    private final NotificationApplicationService notificationApplicationService;
    private final NotificationAccessGuard notificationAccessGuard;

    public NotificationController(NotificationApplicationService notificationApplicationService,
                                  NotificationAccessGuard notificationAccessGuard) {
        this.notificationApplicationService = notificationApplicationService;
        this.notificationAccessGuard = notificationAccessGuard;
    }

    @GetMapping("/users/{userId}")
    public ApiResponse<List<NotificationResponse>> getNotificationsForUser(@PathVariable UUID userId) {
        notificationAccessGuard.assertCanAccess(userId);
        return ApiResponse.success(notificationApplicationService.getNotificationsForUser(userId).stream()
                .map(NotificationResponse::from)
                .toList());
    }

    public record NotificationResponse(
            String notificationId,
            String userId,
            String channel,
            String eventType,
            String status,
            String recipient,
            String subject,
            String body,
            String correlationId,
            String sourceEventKey,
            String lastError,
            String sentAt,
            String createdAt,
            String updatedAt
    ) {
        private static NotificationResponse from(NotificationRecord notificationRecord) {
            return new NotificationResponse(
                    notificationRecord.notificationId().toString(),
                    notificationRecord.userId().toString(),
                    notificationRecord.channel().name(),
                    notificationRecord.eventType(),
                    notificationRecord.status().name(),
                    notificationRecord.recipient(),
                    notificationRecord.subject(),
                    notificationRecord.body(),
                    notificationRecord.correlationId(),
                    notificationRecord.sourceEventKey(),
                    notificationRecord.lastError(),
                    notificationRecord.sentAt() == null ? null : notificationRecord.sentAt().toString(),
                    notificationRecord.createdAt() == null ? null : notificationRecord.createdAt().toString(),
                    notificationRecord.updatedAt() == null ? null : notificationRecord.updatedAt().toString()
            );
        }
    }
}

