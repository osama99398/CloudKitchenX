package org.dev.cloudkitchenx.user.application;

import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.user.domain.UserProfile;
import org.dev.cloudkitchenx.user.domain.UserProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class UserProfileApplicationService {

    private final UserProfileRepository userProfileRepository;

    public UserProfileApplicationService(UserProfileRepository userProfileRepository) {
        this.userProfileRepository = userProfileRepository;
    }

    @Transactional(readOnly = true)
    public UserProfile getProfile(UUID userId) {
        return userProfileRepository.findById(userId)
                .orElseThrow(() -> new DomainException(
                        "USER_PROFILE_NOT_FOUND",
                        "User profile was not found.",
                        HttpStatus.NOT_FOUND
                ));
    }

    @Transactional(readOnly = true)
    public List<UserProfile.Address> getAddresses(UUID userId) {
        return getProfile(userId).addresses();
    }

    @Transactional
    public UserProfile addAddress(UUID userId,
                                  String label,
                                  String line1,
                                  String city,
                                  String state,
                                  String postalCode,
                                  String country) {
        UserProfile updatedProfile = getProfile(userId).addAddress(
                new UserProfile.Address(label, line1, city, state, postalCode, country)
        );
        return userProfileRepository.save(updatedProfile);
    }
}

