package com.techtide.stay.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Issues and verifies the HS256 access and refresh tokens. */
@Service
public class JwtService {
    /** Kind of token; an access token can never be used as a refresh token or vice versa. */
    public enum Type { ACCESS, REFRESH }

    private final SecretKey key;
    private final Duration accessTtl;
    private final Duration refreshTtl;
    private final Clock clock;

    /**
     * @param secret     signing secret, at least 32 characters
     * @param accessTtl  lifetime of access tokens
     * @param refreshTtl lifetime of refresh tokens
     * @param clock      time source
     */
    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.access-ttl}") Duration accessTtl,
                      @Value("${app.jwt.refresh-ttl}") Duration refreshTtl, Clock clock) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTtl = accessTtl;
        this.refreshTtl = refreshTtl;
        this.clock = clock;
    }

    /**
     * @param userId subject of the token
     * @param type   access or refresh
     * @return a signed compact JWT
     */
    public String issue(UUID userId, Type type) {
        Date now = Date.from(clock.instant());
        Duration ttl = type == Type.ACCESS ? accessTtl : refreshTtl;
        return Jwts.builder().subject(userId.toString()).claim("typ", type.name())
                .issuedAt(now).expiration(Date.from(clock.instant().plus(ttl))).signWith(key).compact();
    }

    /**
     * @param token    compact JWT from the client
     * @param expected the token type this caller accepts
     * @return the user id, or empty if the token is invalid, expired or of the wrong type
     */
    public Optional<UUID> verify(String token, Type expected) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!expected.name().equals(claims.get("typ", String.class))) {
                return Optional.empty();
            }
            return Optional.of(UUID.fromString(claims.getSubject()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
