package org.dev.cloudkitchenx.notification.security;

import org.dev.cloudkitchenx.shared.identity.PlatformRole;

import java.util.UUID;

public record AuthenticatedUser(UUID userId, PlatformRole role) {
}

