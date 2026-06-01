package org.dev.cloudkitchenx.user.security;

import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class UserAccessGuard {

    public void assertCanAccess(UUID targetUserId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)) {
            throw new DomainException(
                    "USER_AUTHENTICATION_REQUIRED",
                    "A trusted authenticated user context is required.",
                    HttpStatus.UNAUTHORIZED
            );
        }

        if (!authenticatedUser.userId().equals(targetUserId) && authenticatedUser.role() != PlatformRole.PLATFORM_ADMIN) {
            throw new DomainException(
                    "USER_ACCESS_FORBIDDEN",
                    "You are not allowed to access another user's profile.",
                    HttpStatus.FORBIDDEN
            );
        }
    }
}

