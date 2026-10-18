package co.za.diwakae.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Service
public class JwtService {

    private static final String PLACEHOLDER_SECRET_PREFIX = "change-me";
    private static final String PROD_PROFILE = "prod";

    private final SecretKey secretKey;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs,
            Environment environment) {
        validateSecret(secret, environment.acceptsProfiles(Profiles.of(PROD_PROFILE)));
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    /**
     * Fails fast on a blank or placeholder signing secret so production can never start
     * with the committed development default. Non-production profiles keep the placeholder
     * working for local development.
     */
    static void validateSecret(String secret, boolean prod) {
        if (!prod) {
            return;
        }
        if (secret == null || secret.isBlank() || secret.startsWith(PLACEHOLDER_SECRET_PREFIX)) {
            throw new IllegalStateException(
                    "app.jwt.secret must be set to a non-placeholder value in the prod profile; "
                            + "generate one with `openssl rand -base64 48` and inject it via environment variable");
        }
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getEmail())
                .claim(JwtClaim.ROLE.getKey(), user.getRole().name())
                .claim(JwtClaim.UID.getKey(), user.getId())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMs)))
                .signWith(secretKey)
                .compact();
    }

    /**
     * Verifies the token's signature and expiry exactly once and returns the typed principal.
     * Returns {@link Optional#empty()} for any invalid, expired, malformed, or missing-claim token.
     */
    public Optional<AuthenticatedUser> parse(String token) {
        if (token == null) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String email = claims.getSubject();
            String role = claims.get(JwtClaim.ROLE.getKey(), String.class);
            Long id = toLong(claims.get(JwtClaim.UID.getKey()));

            if (email == null || role == null || id == null) {
                return Optional.empty();
            }

            return Optional.of(new AuthenticatedUser(id, email, Role.valueOf(role)));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String string) {
            try {
                return Long.valueOf(string);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public String extractEmail(String token) {
        return extractClaims(token).getSubject();
    }

    public String extractRole(String token) {
        return extractClaims(token).get(JwtClaim.ROLE.getKey(), String.class);
    }

    private Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}