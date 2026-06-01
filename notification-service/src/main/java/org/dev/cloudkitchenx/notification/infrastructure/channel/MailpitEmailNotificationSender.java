package org.dev.cloudkitchenx.notification.infrastructure.channel;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.notification.email", name = "transport", havingValue = "smtp", matchIfMissing = true)
public class MailpitEmailNotificationSender implements NotificationChannelSender {

    private static final Logger logger = LoggerFactory.getLogger(MailpitEmailNotificationSender.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public MailpitEmailNotificationSender(JavaMailSender mailSender,
                                          @Value("${cloudkitchenx.notification.email.from:no-reply@cloudkitchenx.local}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public void send(NotificationMessage message) {
        SimpleMailMessage mailMessage = new SimpleMailMessage();
        mailMessage.setFrom(fromAddress);
        mailMessage.setTo(message.recipient());
        mailMessage.setSubject(message.subject() == null || message.subject().isBlank()
                ? "CloudKitchenX notification"
                : message.subject());
        mailMessage.setText(message.body());
        mailSender.send(mailMessage);
        logger.info("Sent EMAIL notification via SMTP to={} subject={} from={}", message.recipient(), mailMessage.getSubject(), fromAddress);
    }
}

