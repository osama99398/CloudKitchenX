package org.dev.cloudkitchenx.payment.security;

import org.dev.cloudkitchenx.shared.identity.PlatformRole;

import java.util.UUID;

public record AuthenticatedUser(UUID userId, PlatformRole role) {
}

