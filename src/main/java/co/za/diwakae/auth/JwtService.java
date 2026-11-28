package co.za.diwakae.auth;

import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;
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
        requireValidConfiguration(secret, environment);
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    /**
     * Fails fast on a blank or placeholder signing secret so production can never start with the
     * committed development default. The development profile deliberately keeps the placeholder
     * working for local work.
     */
    private static void requireValidConfiguration(String secret, Environment environment) {
        Objects.requireNonNull(environment, "environment");
        if (environment.acceptsProfiles(Profiles.of(PROD_PROFILE))) {
            requireProdSecret(secret);
        } else {
            allowDevSecret(secret);
        }
    }

    /** Rejects a secret production must never use: absent, blank, or the committed placeholder. */
    static void requireProdSecret(String secret) {
        if (secret == null || secret.isBlank() || secret.startsWith(PLACEHOLDER_SECRET_PREFIX)) {
            throw new IllegalStateException(
                    "app.jwt.secret must be set to a non-placeholder value in the prod profile; "
                            + "generate one with `openssl rand -base64 48` and inject it via environment variable");
        }
    }

    /** Development accepts the committed placeholder, but still needs a value to derive a key from. */
    static void allowDevSecret(String secret) {
        Objects.requireNonNull(secret, "secret");
    }

    /** Issues a token for {@code user} stamped with the current instant. */
    public String generateToken(User user) {
        return generateToken(user, Instant.now());
    }

    /**
     * Issues a token stamped with an explicit instant. Package-private so a test can assert the
     * exact {@code iat} and {@code exp} values without controlling the wall clock.
     */
    String generateToken(User user, Instant issuedAt) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(issuedAt, "issuedAt");
        return Jwts.builder()
                .subject(user.getEmail())
                .claim(JwtClaim.ROLE.getKey(), user.getRole().name())
                .claim(JwtClaim.UID.getKey(), user.getId())
                .issuedAt(JwtClaimTimes.issuedAt(issuedAt))
                .expiration(JwtClaimTimes.expiration(issuedAt.plusMillis(expirationMs)))
                .signWith(secretKey)
                .compact();
    }

    /**
     * The single verification path. Verifies the token's signature and expiry and returns the typed
     * principal, or {@link Optional#empty()} for any invalid, expired, malformed, or missing-claim
     * token.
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

            if (email == null || role == null) {
                return Optional.empty();
            }

            return toLong(claims.get(JwtClaim.UID.getKey()))
                    .map(id -> new AuthenticatedUser(id, email, Role.valueOf(role)));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Optional<Long> toLong(Object value) {
        if (value instanceof Number number) {
            return Optional.of(number.longValue());
        }
        if (value instanceof String string) {
            try {
                return Optional.of(Long.valueOf(string));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }
}
