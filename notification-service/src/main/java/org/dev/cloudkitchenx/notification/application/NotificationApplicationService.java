package org.dev.cloudkitchenx.notification.application;

import org.dev.cloudkitchenx.notification.domain.NotificationChannel;
import org.dev.cloudkitchenx.notification.domain.NotificationRecord;
import org.dev.cloudkitchenx.notification.domain.NotificationStatus;
import org.dev.cloudkitchenx.notification.domain.NotificationTemplate;
import org.dev.cloudkitchenx.notification.infrastructure.channel.NotificationChannelSender;
import org.dev.cloudkitchenx.notification.infrastructure.channel.NotificationMessage;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.NotificationRecordEntity;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.NotificationTemplateEntity;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.SpringDataNotificationRecordRepository;
import org.dev.cloudkitchenx.notification.infrastructure.persistence.SpringDataNotificationTemplateRepository;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentFailedEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class NotificationApplicationService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationApplicationService.class);
    private static final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneOffset.UTC);

    private final SpringDataNotificationRecordRepository notificationRecordRepository;
    private final SpringDataNotificationTemplateRepository notificationTemplateRepository;
    private final NotificationTemplateRenderer notificationTemplateRenderer;
    private final UserProfileLookupClient userProfileLookupClient;
    private final OrderLookupClient orderLookupClient;
    private final Map<NotificationChannel, NotificationChannelSender> sendersByChannel;

    public NotificationApplicationService(SpringDataNotificationRecordRepository notificationRecordRepository,
                                          SpringDataNotificationTemplateRepository notificationTemplateRepository,
                                          NotificationTemplateRenderer notificationTemplateRenderer,
                                          UserProfileLookupClient userProfileLookupClient,
                                          OrderLookupClient orderLookupClient,
                                          List<NotificationChannelSender> channelSenders) {
        this.notificationRecordRepository = notificationRecordRepository;
        this.notificationTemplateRepository = notificationTemplateRepository;
        this.notificationTemplateRenderer = notificationTemplateRenderer;
        this.userProfileLookupClient = userProfileLookupClient;
        this.orderLookupClient = orderLookupClient;
        this.sendersByChannel = channelSenders.stream()
                .collect(Collectors.toUnmodifiableMap(NotificationChannelSender::channel, Function.identity()));
    }

    @Transactional(readOnly = true)
    public List<NotificationRecord> getNotificationsForUser(UUID userId) {
        return notificationRecordRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toDomain)
                .toList();
    }

    public void processUserRegistered(UserRegisteredEvent event) {
        dispatchNotifications(List.of(new NotificationDispatch(
                event.userId(),
                NotificationChannel.EMAIL,
                "USER_REGISTERED",
                sourceEventKey("USER_REGISTERED", event.userId()),
                event.email(),
                templateVariables(Map.of(
                        "fullName", event.fullName(),
                        "role", event.role().name()
                )),
                event.correlationId()
        )));
    }

    public void processOrderConfirmed(OrderConfirmedEvent event) {
        UserProfileLookupClient.ResolvedUserProfile userProfile = userProfileLookupClient.getUserProfile(event.customerUserId());
        dispatchNotifications(List.of(new NotificationDispatch(
                event.customerUserId(),
                NotificationChannel.EMAIL,
                "ORDER_CONFIRMED",
                sourceEventKey("ORDER_CONFIRMED", event.orderId()),
                userProfile.email(),
                templateVariables(Map.of(
                        "fullName", userProfile.fullName(),
                        "orderId", event.orderId().toString()
                )),
                event.correlationId()
        )));
    }

    public void processPaymentFailed(PaymentFailedEvent event) {
        UUID userId = orderLookupClient.getCustomerUserId(event.orderId());
        UserProfileLookupClient.ResolvedUserProfile userProfile = userProfileLookupClient.getUserProfile(userId);
        dispatchNotifications(List.of(new NotificationDispatch(
                userId,
                NotificationChannel.EMAIL,
                "PAYMENT_FAILED",
                sourceEventKey("PAYMENT_FAILED", event.paymentId(), event.attemptCount()),
                userProfile.email(),
                templateVariables(Map.of(
                        "fullName", userProfile.fullName(),
                        "orderId", event.orderId().toString(),
                        "amount", formatAmount(event.amount()),
                        "attemptCount", Integer.toString(event.attemptCount()),
                        "reasonCode", event.reasonCode()
                )),
                event.correlationId()
        )));
    }

    public void processAgentAssigned(DeliveryAgentAssignedEvent event) {
        UUID userId = orderLookupClient.getCustomerUserId(event.orderId());
        UserProfileLookupClient.ResolvedUserProfile userProfile = userProfileLookupClient.getUserProfile(userId);
        dispatchNotifications(List.of(new NotificationDispatch(
                userId,
                NotificationChannel.SMS,
                "AGENT_ASSIGNED",
                sourceEventKey("AGENT_ASSIGNED", event.assignmentId()),
                userProfile.smsRecipient(),
                templateVariables(Map.of(
                        "orderId", event.orderId().toString(),
                        "agentName", event.agentName(),
                        "agentPhone", event.agentPhone(),
                        "estimatedDeliveryTime", formatInstant(event.estimatedDeliveryTime())
                )),
                event.correlationId()
        )));
    }

    public void processOrderDelivered(OrderDeliveredEvent event) {
        UUID userId = orderLookupClient.getCustomerUserId(event.orderId());
        UserProfileLookupClient.ResolvedUserProfile userProfile = userProfileLookupClient.getUserProfile(userId);
        dispatchNotifications(List.of(
                new NotificationDispatch(
                        userId,
                        NotificationChannel.EMAIL,
                        "ORDER_DELIVERED",
                        sourceEventKey("ORDER_DELIVERED", event.assignmentId()),
                        userProfile.email(),
                        templateVariables(Map.of(
                                "fullName", userProfile.fullName(),
                                "orderId", event.orderId().toString(),
                                "deliveredAt", formatInstant(event.deliveredAt())
                        )),
                        event.correlationId()
                ),
                new NotificationDispatch(
                        userId,
                        NotificationChannel.SMS,
                        "ORDER_DELIVERED",
                        sourceEventKey("ORDER_DELIVERED", event.assignmentId()),
                        userProfile.smsRecipient(),
                        templateVariables(Map.of(
                                "orderId", event.orderId().toString(),
                                "deliveredAt", formatInstant(event.deliveredAt())
                        )),
                        event.correlationId()
                )
        ));
    }

    private void dispatchNotifications(List<NotificationDispatch> notifications) {
        for (NotificationDispatch notification : notifications) {
            dispatchNotification(notification);
        }
    }

    @Transactional
    protected void dispatchNotification(NotificationDispatch notification) {
        NotificationRecordEntity existingRecord = notificationRecordRepository
                .findBySourceEventKeyAndChannel(notification.sourceEventKey(), notification.channel())
                .orElse(null);
        if (existingRecord != null && existingRecord.getStatus() == NotificationStatus.SENT) {
            logger.info("Skipping duplicate notification eventType={} sourceEventKey={} channel={}",
                    notification.eventType(),
                    notification.sourceEventKey(),
                    notification.channel());
            return;
        }

        NotificationTemplate template = notificationTemplateRepository
                .findByEventTypeAndChannel(notification.eventType(), notification.channel())
                .map(this::toDomain)
                .orElseThrow(() -> new DomainException(
                        "NOTIFICATION_TEMPLATE_NOT_FOUND",
                        "Notification template is missing for event type " + notification.eventType() + " and channel " + notification.channel() + ".",
                        HttpStatus.INTERNAL_SERVER_ERROR
                ));
        NotificationTemplateRenderer.RenderedTemplate renderedTemplate = notificationTemplateRenderer.render(template, notification.templateVariables());
        NotificationChannelSender sender = sendersByChannel.get(notification.channel());
        if (sender == null) {
            throw new DomainException(
                    "NOTIFICATION_CHANNEL_UNSUPPORTED",
                    "No sender is configured for channel " + notification.channel() + ".",
                    HttpStatus.INTERNAL_SERVER_ERROR
            );
        }

        NotificationRecordEntity entity = existingRecord == null ? new NotificationRecordEntity() : existingRecord;
        if (entity.getNotificationId() == null) {
            entity.setNotificationId(UUID.randomUUID());
        }
        populateRecord(entity, notification, normalize(renderedTemplate.subject()), renderedTemplate.body());

        try {
            sender.send(new NotificationMessage(entity.getRecipient(), entity.getSubject(), entity.getBody()));
            entity.setStatus(NotificationStatus.SENT);
            entity.setSentAt(Instant.now());
            entity.setLastError(null);
            notificationRecordRepository.save(entity);
            logger.info("Notification sent eventType={} userId={} channel={} recipient={}",
                    notification.eventType(),
                    notification.userId(),
                    notification.channel(),
                    notification.recipient());
        } catch (RuntimeException exception) {
            entity.setStatus(NotificationStatus.FAILED);
            entity.setSentAt(null);
            entity.setLastError(truncate(exception.getMessage()));
            notificationRecordRepository.save(entity);
            throw exception;
        }
    }

    private void populateRecord(NotificationRecordEntity entity,
                                NotificationDispatch notification,
                                String subject,
                                String body) {
        entity.setUserId(notification.userId());
        entity.setChannel(notification.channel());
        entity.setEventType(notification.eventType());
        entity.setRecipient(notification.recipient());
        entity.setSubject(subject);
        entity.setBody(body);
        entity.setSourceEventKey(notification.sourceEventKey());
        entity.setCorrelationId(notification.correlationId());
    }

    private NotificationRecord toDomain(NotificationRecordEntity entity) {
        return new NotificationRecord(
                entity.getNotificationId(),
                entity.getUserId(),
                entity.getChannel(),
                entity.getEventType(),
                entity.getStatus(),
                entity.getRecipient(),
                entity.getSubject(),
                entity.getBody(),
                entity.getSourceEventKey(),
                entity.getCorrelationId(),
                entity.getLastError(),
                entity.getSentAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private NotificationTemplate toDomain(NotificationTemplateEntity entity) {
        return new NotificationTemplate(
                entity.getTemplateId(),
                entity.getEventType(),
                entity.getChannel(),
                entity.getSubjectTemplate(),
                entity.getBodyTemplate(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private Map<String, String> templateVariables(Map<String, String> variables) {
        return new LinkedHashMap<>(variables);
    }

    private String sourceEventKey(String eventType, Object... parts) {
        return eventType + ":" + java.util.Arrays.stream(parts)
                .map(String::valueOf)
                .collect(Collectors.joining(":"));
    }

    private String formatAmount(BigDecimal amount) {
        return amount == null ? "0.00" : amount.stripTrailingZeros().toPlainString();
    }

    private String formatInstant(Instant instant) {
        return instant == null ? "n/a" : TIMESTAMP_FORMATTER.format(instant);
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String truncate(String value) {
        if (value == null || value.isBlank()) {
            return "Notification delivery failed.";
        }
        return value.length() <= 500 ? value : value.substring(0, 500);
    }

    private record NotificationDispatch(
            UUID userId,
            NotificationChannel channel,
            String eventType,
            String sourceEventKey,
            String recipient,
            Map<String, String> templateVariables,
            String correlationId
    ) {
    }
}

