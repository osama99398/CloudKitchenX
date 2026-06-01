package org.dev.cloudkitchenx.identity.domain;

import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository {

    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findById(UUID userId);

    UserAccount save(UserAccount userAccount);
}

