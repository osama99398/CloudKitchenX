package org.dev.cloudkitchenx.user.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.dev.cloudkitchenx.user.application.UserProfileApplicationService;
import org.dev.cloudkitchenx.user.domain.UserProfile;
import org.dev.cloudkitchenx.user.security.UserAccessGuard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/users")
public class UserProfileController {

    private final UserProfileApplicationService userProfileApplicationService;
    private final UserAccessGuard userAccessGuard;

    public UserProfileController(UserProfileApplicationService userProfileApplicationService,
                                 UserAccessGuard userAccessGuard) {
        this.userProfileApplicationService = userProfileApplicationService;
        this.userAccessGuard = userAccessGuard;
    }

    @GetMapping("/{userId}")
    public ApiResponse<UserProfileResponse> getProfile(@PathVariable UUID userId) {
        userAccessGuard.assertCanAccess(userId);
        return ApiResponse.success(UserProfileResponse.from(userProfileApplicationService.getProfile(userId)));
    }

    @GetMapping("/{userId}/addresses")
    public ApiResponse<List<AddressResponse>> getAddresses(@PathVariable UUID userId) {
        userAccessGuard.assertCanAccess(userId);
        return ApiResponse.success(userProfileApplicationService.getAddresses(userId).stream()
                .map(AddressResponse::from)
                .toList());
    }

    @PostMapping("/{userId}/addresses")
    public ApiResponse<UserProfileResponse> addAddress(@PathVariable UUID userId,
                                                       @Valid @RequestBody AddAddressRequest request) {
        userAccessGuard.assertCanAccess(userId);
        UserProfile userProfile = userProfileApplicationService.addAddress(
                userId,
                request.label(),
                request.line1(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.country()
        );
        return ApiResponse.success(UserProfileResponse.from(userProfile));
    }

    public record AddAddressRequest(
            @NotBlank @Size(max = 50) String label,
            @NotBlank @Size(max = 120) String line1,
            @NotBlank @Size(max = 80) String city,
            @NotBlank @Size(max = 80) String state,
            @NotBlank @Size(max = 20) String postalCode,
            @NotBlank @Size(max = 80) String country
    ) {
    }

    public record UserProfileResponse(
            String userId,
            String email,
            String fullName,
            String role,
            List<AddressResponse> addresses,
            String createdAt
    ) {
        private static UserProfileResponse from(UserProfile userProfile) {
            return new UserProfileResponse(
                    userProfile.userId().toString(),
                    userProfile.email(),
                    userProfile.fullName(),
                    userProfile.role().name(),
                    userProfile.addresses().stream().map(AddressResponse::from).toList(),
                    userProfile.createdAt().toString()
            );
        }
    }

    public record AddressResponse(
            String label,
            String line1,
            String city,
            String state,
            String postalCode,
            String country
    ) {
        private static AddressResponse from(UserProfile.Address address) {
            return new AddressResponse(
                    address.label(),
                    address.line1(),
                    address.city(),
                    address.state(),
                    address.postalCode(),
                    address.country()
            );
        }
    }
}

