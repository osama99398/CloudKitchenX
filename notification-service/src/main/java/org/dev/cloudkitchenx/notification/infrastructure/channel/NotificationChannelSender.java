package org.dev.cloudkitchenx.notification.infrastructure.channel;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;

public interface NotificationChannelSender {

    NotificationChannel channel();

    void send(NotificationMessage message);
}

