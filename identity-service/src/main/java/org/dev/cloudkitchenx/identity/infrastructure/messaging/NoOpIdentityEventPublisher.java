package org.dev.cloudkitchenx.identity.infrastructure.messaging;

import org.dev.cloudkitchenx.identity.application.IdentityEventPublisher;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpIdentityEventPublisher implements IdentityEventPublisher {

    @Override
    public void publishUserRegistered(UserRegisteredEvent event) {
        // Messaging is optional outside LocalStack / Docker-backed environments.
    }
}


