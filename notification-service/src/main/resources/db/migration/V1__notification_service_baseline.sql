CREATE SCHEMA IF NOT EXISTS notifications;

CREATE TABLE IF NOT EXISTS notifications.notifications (
    notification_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    channel VARCHAR(20) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    status VARCHAR(20) NOT NULL,
    recipient VARCHAR(240) NOT NULL,
    subject VARCHAR(200),
    body VARCHAR(4000) NOT NULL,
    source_event_key VARCHAR(160) NOT NULL,
    correlation_id VARCHAR(120),
    last_error VARCHAR(500),
    sent_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_notification_source_event_channel UNIQUE (source_event_key, channel)
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_created_at
    ON notifications.notifications (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS notifications.notification_templates (
    template_id UUID PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    subject_template VARCHAR(200),
    body_template VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_notification_template_event_channel UNIQUE (event_type, channel)
);

INSERT INTO notifications.notification_templates (template_id, event_type, channel, subject_template, body_template, created_at, updated_at)
VALUES
    ('00000000-0000-0000-0000-000000000101', 'USER_REGISTERED', 'EMAIL', 'Welcome to CloudKitchenX, {{fullName}}!', 'Hi {{fullName}}, welcome to CloudKitchenX. Your {{role}} account is ready to go.', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000102', 'ORDER_CONFIRMED', 'EMAIL', 'Order {{orderId}} confirmed', 'Hi {{fullName}}, your order {{orderId}} has been confirmed and is now being prepared.', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000103', 'PAYMENT_FAILED', 'EMAIL', 'Payment issue for order {{orderId}}', 'Hi {{fullName}}, we could not process payment for order {{orderId}}. Attempt {{attemptCount}} failed because {{reasonCode}}. Amount: {{amount}}.', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000104', 'AGENT_ASSIGNED', 'SMS', NULL, 'CloudKitchenX: {{agentName}} has been assigned to order {{orderId}}. Contact {{agentPhone}}. ETA: {{estimatedDeliveryTime}}.', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000105', 'ORDER_DELIVERED', 'EMAIL', 'Order {{orderId}} delivered', 'Hi {{fullName}}, your order {{orderId}} was delivered at {{deliveredAt}}. Enjoy your meal!', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000106', 'ORDER_DELIVERED', 'SMS', NULL, 'CloudKitchenX: order {{orderId}} was delivered at {{deliveredAt}}. Enjoy!', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (event_type, channel) DO NOTHING;

