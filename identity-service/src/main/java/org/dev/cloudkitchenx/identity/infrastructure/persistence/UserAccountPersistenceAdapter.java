package org.dev.cloudkitchenx.identity.infrastructure.persistence;

import org.dev.cloudkitchenx.identity.domain.UserAccount;
import org.dev.cloudkitchenx.identity.domain.UserAccountRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class UserAccountPersistenceAdapter implements UserAccountRepository {

    private final JpaUserAccountRepository jpaUserAccountRepository;

    public UserAccountPersistenceAdapter(JpaUserAccountRepository jpaUserAccountRepository) {
        this.jpaUserAccountRepository = jpaUserAccountRepository;
    }

    @Override
    public Optional<UserAccount> findByEmail(String email) {
        return jpaUserAccountRepository.findByEmail(email).map(this::toDomain);
    }

    @Override
    public Optional<UserAccount> findById(UUID userId) {
        return jpaUserAccountRepository.findById(userId).map(this::toDomain);
    }

    @Override
    public UserAccount save(UserAccount userAccount) {
        UserAccountEntity entity = new UserAccountEntity();
        entity.setUserId(userAccount.userId());
        entity.setEmail(userAccount.email());
        entity.setPasswordHash(userAccount.passwordHash());
        entity.setFullName(userAccount.fullName());
        entity.setRole(userAccount.role());
        entity.setCreatedAt(userAccount.createdAt());
        UserAccountEntity saved = jpaUserAccountRepository.saveAndFlush(entity);
        return toDomain(saved);
    }

    private UserAccount toDomain(UserAccountEntity entity) {
        return new UserAccount(
                entity.getUserId(),
                entity.getEmail(),
                entity.getPasswordHash(),
                entity.getFullName(),
                entity.getRole(),
                entity.getCreatedAt()
        );
    }
}

