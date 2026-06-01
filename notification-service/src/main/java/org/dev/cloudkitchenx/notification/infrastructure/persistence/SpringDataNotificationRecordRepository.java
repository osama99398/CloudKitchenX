package org.dev.cloudkitchenx.notification.infrastructure.persistence;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataNotificationRecordRepository extends JpaRepository<NotificationRecordEntity, UUID> {

    Optional<NotificationRecordEntity> findBySourceEventKeyAndChannel(String sourceEventKey, NotificationChannel channel);

    List<NotificationRecordEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
}

