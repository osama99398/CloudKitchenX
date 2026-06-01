package org.dev.cloudkitchenx.user.infrastructure.persistence;

import org.dev.cloudkitchenx.user.domain.UserProfile;
import org.dev.cloudkitchenx.user.domain.UserProfileRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaUserProfileRepository implements UserProfileRepository {

    private final SpringDataUserProfileRepository springDataRepo;

    public JpaUserProfileRepository(SpringDataUserProfileRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public Optional<UserProfile> findById(UUID userId) {
        return springDataRepo.findById(userId).map(this::toDomain);
    }

    @Override
    public UserProfile save(UserProfile userProfile) {
        UserProfileEntity entity = springDataRepo.findById(userProfile.userId())
                .orElse(new UserProfileEntity());
        entity.setUserId(userProfile.userId());
        entity.setEmail(userProfile.email());
        entity.setFullName(userProfile.fullName());
        entity.setRole(userProfile.role());
        entity.setCreatedAt(userProfile.createdAt());

        entity.getAddresses().clear();
        userProfile.addresses().forEach(address -> {
            UserAddressEmbeddable embeddable = new UserAddressEmbeddable();
            embeddable.setLabel(address.label());
            embeddable.setLine1(address.line1());
            embeddable.setCity(address.city());
            embeddable.setState(address.state());
            embeddable.setPostalCode(address.postalCode());
            embeddable.setCountry(address.country());
            entity.getAddresses().add(embeddable);
        });

        return toDomain(springDataRepo.save(entity));
    }

    private UserProfile toDomain(UserProfileEntity entity) {
        List<UserProfile.Address> addresses = entity.getAddresses().stream()
                .map(address -> new UserProfile.Address(
                        address.getLabel(),
                        address.getLine1(),
                        address.getCity(),
                        address.getState(),
                        address.getPostalCode(),
                        address.getCountry()
                ))
                .toList();

        return new UserProfile(
                entity.getUserId(),
                entity.getEmail(),
                entity.getFullName(),
                entity.getRole(),
                addresses,
                entity.getCreatedAt()
        );
    }
}

