package org.dev.cloudkitchenx.delivery.security;

import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class DeliveryAccessGuard {

    public AuthenticatedUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)) {
            throw new DomainException(
                    "DELIVERY_AUTHENTICATION_REQUIRED",
                    "A trusted authenticated user context is required.",
                    HttpStatus.UNAUTHORIZED
            );
        }
        return authenticatedUser;
    }

    public void assertPlatformAdmin() {
        AuthenticatedUser authenticatedUser = currentUser();
        if (authenticatedUser.role() != PlatformRole.PLATFORM_ADMIN) {
            throw new DomainException(
                    "DELIVERY_ACCESS_FORBIDDEN",
                    "Only platform administrators may manage delivery configuration.",
                    HttpStatus.FORBIDDEN
            );
        }
    }

    public void assertDeliveryOperator() {
        AuthenticatedUser authenticatedUser = currentUser();
        if (authenticatedUser.role() != PlatformRole.PLATFORM_ADMIN
                && authenticatedUser.role() != PlatformRole.DELIVERY_PARTNER) {
            throw new DomainException(
                    "DELIVERY_ACCESS_FORBIDDEN",
                    "Only delivery operators may access delivery workflows.",
                    HttpStatus.FORBIDDEN
            );
        }
    }
}

