package org.dev.cloudkitchenx.notification.infrastructure.channel;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LoggingSmsNotificationSender implements NotificationChannelSender {

    private static final Logger logger = LoggerFactory.getLogger(LoggingSmsNotificationSender.class);

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public void send(NotificationMessage message) {
        logger.info("Sending SMS notification to={} body={}", message.recipient(), message.body());
    }
}

