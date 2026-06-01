package org.dev.cloudkitchenx.identity.application;

import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;

public interface IdentityEventPublisher {

    void publishUserRegistered(UserRegisteredEvent event);
}

