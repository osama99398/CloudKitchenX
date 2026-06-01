package org.dev.cloudkitchenx.restaurant.security;

import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class RestaurantAccessGuard {

    public AuthenticatedUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)) {
            throw new DomainException(
                    "RESTAURANT_AUTHENTICATION_REQUIRED",
                    "A trusted authenticated user context is required.",
                    HttpStatus.UNAUTHORIZED
            );
        }
        return authenticatedUser;
    }

    public void assertCanCreateForOwner(UUID ownerUserId) {
        AuthenticatedUser authenticatedUser = currentUser();
        if (!authenticatedUser.userId().equals(ownerUserId) && authenticatedUser.role() != PlatformRole.PLATFORM_ADMIN) {
            throw new DomainException(
                    "RESTAURANT_ACCESS_FORBIDDEN",
                    "You are not allowed to create a restaurant for another owner.",
                    HttpStatus.FORBIDDEN
            );
        }
    }

    public void assertCanManageRestaurant(UUID ownerUserId) {
        AuthenticatedUser authenticatedUser = currentUser();
        if (!authenticatedUser.userId().equals(ownerUserId) && authenticatedUser.role() != PlatformRole.PLATFORM_ADMIN) {
            throw new DomainException(
                    "RESTAURANT_ACCESS_FORBIDDEN",
                    "You are not allowed to modify this restaurant.",
                    HttpStatus.FORBIDDEN
            );
        }
    }
}

