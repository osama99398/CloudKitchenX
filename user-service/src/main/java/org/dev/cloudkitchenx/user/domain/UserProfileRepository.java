package org.dev.cloudkitchenx.user.domain;

import java.util.Optional;
import java.util.UUID;

public interface UserProfileRepository {

    Optional<UserProfile> findById(UUID userId);

    UserProfile save(UserProfile userProfile);
}

