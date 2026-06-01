package org.dev.cloudkitchenx.user.application;

import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.user.domain.UserProfile;
import org.dev.cloudkitchenx.user.domain.UserProfileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserProfileProvisioningService {

    private static final Logger logger = LoggerFactory.getLogger(UserProfileProvisioningService.class);

    private final UserProfileRepository userProfileRepository;

    public UserProfileProvisioningService(UserProfileRepository userProfileRepository) {
        this.userProfileRepository = userProfileRepository;
    }

    @Transactional
    public void provisionProfile(UserRegisteredEvent event) {
        if (userProfileRepository.findById(event.userId()).isPresent()) {
            logger.info("Skipping duplicate USER_REGISTERED profile provisioning for userId={}", event.userId());
            return;
        }

        userProfileRepository.save(new UserProfile(
                event.userId(),
                event.email(),
                event.fullName(),
                event.role(),
                List.of(),
                event.occurredAt()
        ));

        logger.info("Provisioned profile for userId={} via USER_REGISTERED event", event.userId());
    }
}

