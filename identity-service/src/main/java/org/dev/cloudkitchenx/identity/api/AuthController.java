package org.dev.cloudkitchenx.identity.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.dev.cloudkitchenx.identity.application.AuthApplicationService;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthApplicationService authApplicationService;

    public AuthController(AuthApplicationService authApplicationService) {
        this.authApplicationService = authApplicationService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthApplicationService.AuthResult authResult = authApplicationService.register(
                request.email(),
                request.password(),
                request.fullName(),
                request.role()
        );
        return ApiResponse.success(AuthResponse.from(authResult));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthApplicationService.AuthResult authResult = authApplicationService.login(
                request.email(),
                request.password()
        );
        return ApiResponse.success(AuthResponse.from(authResult));
    }

    @GetMapping("/validate")
    public ApiResponse<ValidatedTokenResponse> validate(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            throw new DomainException(
                    "IDENTITY_AUTHORIZATION_HEADER_INVALID",
                    "Authorization header must use the Bearer scheme.",
                    HttpStatus.UNAUTHORIZED
            );
        }

        AuthApplicationService.ValidatedToken validatedToken =
                authApplicationService.validate(authorizationHeader.substring(7));
        return ApiResponse.success(ValidatedTokenResponse.from(validatedToken));
    }

    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotNull PlatformRole role
    ) {
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record AuthResponse(
            String userId,
            String email,
            String fullName,
            String role,
            String tokenType,
            String accessToken,
            String issuedAt,
            String expiresAt,
            boolean newlyRegistered
    ) {
        private static AuthResponse from(AuthApplicationService.AuthResult authResult) {
            return new AuthResponse(
                    authResult.userId().toString(),
                    authResult.email(),
                    authResult.fullName(),
                    authResult.role().name(),
                    authResult.tokenType(),
                    authResult.accessToken(),
                    authResult.issuedAt().toString(),
                    authResult.expiresAt().toString(),
                    authResult.newlyRegistered()
            );
        }
    }

    public record ValidatedTokenResponse(
            String userId,
            String email,
            String role,
            String expiresAt
    ) {
        private static ValidatedTokenResponse from(AuthApplicationService.ValidatedToken validatedToken) {
            return new ValidatedTokenResponse(
                    validatedToken.userId().toString(),
                    validatedToken.email(),
                    validatedToken.role().name(),
                    validatedToken.expiresAt().toString()
            );
        }
    }
}


