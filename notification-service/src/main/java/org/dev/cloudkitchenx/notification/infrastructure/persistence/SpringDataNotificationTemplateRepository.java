package org.dev.cloudkitchenx.notification.infrastructure.persistence;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataNotificationTemplateRepository extends JpaRepository<NotificationTemplateEntity, UUID> {

    Optional<NotificationTemplateEntity> findByEventTypeAndChannel(String eventType, NotificationChannel channel);
}

