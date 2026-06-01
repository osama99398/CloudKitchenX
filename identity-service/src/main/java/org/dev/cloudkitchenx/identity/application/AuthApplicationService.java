package org.dev.cloudkitchenx.identity.application;

import org.dev.cloudkitchenx.identity.security.JwtTokenService;
import org.dev.cloudkitchenx.identity.domain.UserAccount;
import org.dev.cloudkitchenx.identity.domain.UserAccountRepository;
import org.dev.cloudkitchenx.shared.events.identity.UserRegisteredEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthApplicationService {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final IdentityEventPublisher identityEventPublisher;

    public AuthApplicationService(UserAccountRepository userAccountRepository,
                                  PasswordEncoder passwordEncoder,
                                  JwtTokenService jwtTokenService,
                                  IdentityEventPublisher identityEventPublisher) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.identityEventPublisher = identityEventPublisher;
    }

    @Transactional
    public AuthResult register(String email, String rawPassword, String fullName, PlatformRole role) {
        String normalizedEmail = normalizeEmail(email);
        userAccountRepository.findByEmail(normalizedEmail).ifPresent(existing -> {
            throw new DomainException("IDENTITY_EMAIL_ALREADY_REGISTERED", "An account with this email already exists.", HttpStatus.CONFLICT);
        });

        UserAccount userAccount = new UserAccount(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(rawPassword),
                fullName,
                role,
                Instant.now()
        );
        userAccount = userAccountRepository.save(userAccount);
        identityEventPublisher.publishUserRegistered(new UserRegisteredEvent(
                userAccount.userId(),
                userAccount.email(),
                userAccount.fullName(),
                userAccount.role(),
                userAccount.createdAt(),
                CorrelationContext.current()
        ));
        return buildAuthResult(userAccount, true);
    }

    public AuthResult login(String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        UserAccount userAccount = userAccountRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new DomainException("IDENTITY_INVALID_CREDENTIALS", "Invalid email or password.", HttpStatus.UNAUTHORIZED));

        if (!passwordEncoder.matches(rawPassword, userAccount.passwordHash())) {
            throw new DomainException("IDENTITY_INVALID_CREDENTIALS", "Invalid email or password.", HttpStatus.UNAUTHORIZED);
        }
        return buildAuthResult(userAccount, false);
    }

    public ValidatedToken validate(String token) {
        JwtTokenService.ValidatedJwt validatedJwt = jwtTokenService.validateAndExtract(token);
        return new ValidatedToken(
                UUID.fromString(validatedJwt.claims().getSubject()),
                validatedJwt.claims().get("email", String.class),
                PlatformRole.valueOf(validatedJwt.claims().get("role", String.class)),
                validatedJwt.expiresAt()
        );
    }

    private AuthResult buildAuthResult(UserAccount userAccount, boolean newlyRegistered) {
        JwtTokenService.JwtToken jwtToken = jwtTokenService.generateToken(userAccount.userId(), userAccount.email(), userAccount.role());
        return new AuthResult(userAccount.userId(), userAccount.email(), userAccount.fullName(), userAccount.role(), "Bearer", jwtToken.value(), jwtToken.issuedAt(), jwtToken.expiresAt(), newlyRegistered);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public record AuthResult(UUID userId,
                             String email,
                             String fullName,
                             PlatformRole role,
                             String tokenType,
                             String accessToken,
                             Instant issuedAt,
                             Instant expiresAt,
                             boolean newlyRegistered) {
    }

    public record ValidatedToken(UUID userId, String email, PlatformRole role, Instant expiresAt) {
    }
}

