package org.dev.cloudkitchenx.identity.domain;

import org.dev.cloudkitchenx.shared.identity.PlatformRole;

import java.time.Instant;
import java.util.UUID;

public record UserAccount(
        UUID userId,
        String email,
        String passwordHash,
        String fullName,
        PlatformRole role,
        Instant createdAt
) {
}

