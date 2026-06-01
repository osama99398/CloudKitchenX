package org.dev.cloudkitchenx.user.domain;

import org.dev.cloudkitchenx.shared.identity.PlatformRole;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record UserProfile(
        UUID userId,
        String email,
        String fullName,
        PlatformRole role,
        List<Address> addresses,
        Instant createdAt
) {

    public UserProfile {
        addresses = List.copyOf(addresses);
    }

    public UserProfile addAddress(Address address) {
        List<Address> updatedAddresses = new ArrayList<>(addresses);
        updatedAddresses.add(address);
        return new UserProfile(userId, email, fullName, role, updatedAddresses, createdAt);
    }

    public record Address(
            String label,
            String line1,
            String city,
            String state,
            String postalCode,
            String country
    ) {
    }
}

