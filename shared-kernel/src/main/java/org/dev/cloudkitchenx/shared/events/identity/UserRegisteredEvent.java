package org.dev.cloudkitchenx.shared.events.identity;

import org.dev.cloudkitchenx.shared.identity.PlatformRole;

import java.time.Instant;
import java.util.UUID;

public record UserRegisteredEvent(
        UUID userId,
        String email,
        String fullName,
        PlatformRole role,
        Instant occurredAt,
        String correlationId
) {
}

