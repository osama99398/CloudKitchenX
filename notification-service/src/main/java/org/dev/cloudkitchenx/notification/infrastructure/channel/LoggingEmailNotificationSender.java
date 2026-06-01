package org.dev.cloudkitchenx.notification.infrastructure.channel;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.notification.email", name = "transport", havingValue = "log")
public class LoggingEmailNotificationSender implements NotificationChannelSender {

    private static final Logger logger = LoggerFactory.getLogger(LoggingEmailNotificationSender.class);

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public void send(NotificationMessage message) {
        logger.info("Sending EMAIL notification to={} subject={} body={}", message.recipient(), message.subject(), message.body());
    }
}

