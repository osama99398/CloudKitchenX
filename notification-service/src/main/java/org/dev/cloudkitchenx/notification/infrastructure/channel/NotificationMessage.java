package org.dev.cloudkitchenx.notification.infrastructure.channel;

public record NotificationMessage(String recipient, String subject, String body) {
}

