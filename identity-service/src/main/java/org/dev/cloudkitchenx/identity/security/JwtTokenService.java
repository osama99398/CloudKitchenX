package org.dev.cloudkitchenx.identity.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.dev.cloudkitchenx.identity.config.JwtProperties;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtTokenService {

    private final SecretKey secretKey;
    private final int expiryHours;

    public JwtTokenService(JwtProperties jwtProperties) {
        this.secretKey = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
        this.expiryHours = jwtProperties.expiryHours();
    }

    public JwtToken generateToken(UUID userId, String email, PlatformRole role) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(expiryHours, ChronoUnit.HOURS);

        String value = Jwts.builder()
                .subject(userId.toString())
                .claim("email", email)
                .claim("role", role.name())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey)
                .compact();

        return new JwtToken(value, issuedAt, expiresAt);
    }

    public ValidatedJwt validateAndExtract(String token) {
        Claims claims = parseClaims(token);
        return new ValidatedJwt(claims, claims.getExpiration().toInstant());
    }

    public Claims parseClaims(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public record JwtToken(String value, Instant issuedAt, Instant expiresAt) {
    }

    public record ValidatedJwt(Claims claims, Instant expiresAt) {
    }
}

