package org.dev.cloudkitchenx.notification.security;

import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class NotificationAccessGuard {

    public AuthenticatedUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)) {
            throw new DomainException(
                    "NOTIFICATION_AUTHENTICATION_REQUIRED",
                    "A trusted authenticated user context is required.",
                    HttpStatus.UNAUTHORIZED
            );
        }
        return authenticatedUser;
    }

    public void assertCanAccess(UUID userId) {
        AuthenticatedUser authenticatedUser = currentUser();
        if (authenticatedUser.role() == PlatformRole.PLATFORM_ADMIN || authenticatedUser.userId().equals(userId)) {
            return;
        }
        throw new DomainException(
                "NOTIFICATION_ACCESS_FORBIDDEN",
                "Only the owning customer or a platform administrator may view notification history.",
                HttpStatus.FORBIDDEN
        );
    }
}

