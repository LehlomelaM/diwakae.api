package co.za.diwakae.auth;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-secret-key-at-least-32-bytes-long-1234567890";
    private static final String PLACEHOLDER_SECRET = "change-me-32-bytes-minimum-secret-key-here";
    private static final long EXPIRATION_MS = 86_400_000L;

    private final MockEnvironment environment = new MockEnvironment();
    private final JwtService jwtService = new JwtService(SECRET, EXPIRATION_MS, environment);

    private User user() {
        return User.builder()
        .id(1L)
        .email("venue@example.com")
        .passwordHash("hashed")
        .role(Role.VENUE)
        .build();
    }

    @Test
    void generateToken_embedsEmailAsSubjectAndRoleAndUidAsClaims() {
        String token = jwtService.generateToken(user());

        assertThat(jwtService.extractEmail(token)).isEqualTo("venue@example.com");
        assertThat(jwtService.extractRole(token)).isEqualTo("VENUE");
        assertThat(jwtService.parse(token)).contains(new AuthenticatedUser(1L, "venue@example.com", Role.VENUE));
    }

    @Test
    void parse_returnsTypedPrincipalForValidToken() {
        String token = jwtService.generateToken(user());

        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(1L, "venue@example.com", Role.VENUE));
    }

    @Test
    void parse_returnsEmptyForTamperedToken() {
        String token = jwtService.generateToken(user());
        String tampered = token.substring(0, token.length() - 1) + (token.endsWith("a") ? "b" : "a");

        assertThat(jwtService.parse(tampered)).isEmpty();
    }

    @Test
    void parse_returnsEmptyForExpiredToken() {
        JwtService expired = new JwtService(SECRET, -1000L, environment);
        String token = expired.generateToken(user());

        assertThat(expired.parse(token)).isEmpty();
    }

    @Test
    void parse_returnsEmptyForGarbageToken() {
        assertThat(jwtService.parse("not-a-jwt")).isEmpty();
    }

    @Test
    void parse_returnsEmptyForNullToken() {
        assertThat(jwtService.parse(null)).isEmpty();
    }

    @Test
    void parse_returnsEmptyWhenUidClaimMissing() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), Role.VENUE.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(EXPIRATION_MS)))
                .signWith(key)
                .compact();

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void parse_returnsEmptyWhenRoleClaimInvalid() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), "ADMIN")
                .claim(JwtClaim.UID.getKey(), 1L)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(EXPIRATION_MS)))
                .signWith(key)
                .compact();

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void parse_readsUidWhenSerializedAsString() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), Role.USER.name())
                .claim(JwtClaim.UID.getKey(), "42")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(EXPIRATION_MS)))
                .signWith(key)
                .compact();

        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(42L, "venue@example.com", Role.USER));
    }

    @Test
    void validateToken_returnsTrueForValidToken() {
        String token = jwtService.generateToken(user());
        assertThat(jwtService.validateToken(token)).isTrue();
    }

    @Test
    void validateToken_returnsFalseForTamperedToken() {
        String token = jwtService.generateToken(user());
        String tampered = token.substring(0, token.length() - 1) + (token.endsWith("a") ? "b" : "a");

        assertThat(jwtService.validateToken(tampered)).isFalse();
    }

    @Test
    void validateToken_returnsFalseForExpiredToken() {
        JwtService expired = new JwtService(SECRET, -1000L, environment);
        String token = expired.generateToken(user());

        assertThat(expired.validateToken(token)).isFalse();
    }

    @Test
    void validateToken_returnsFalseForGarbageToken() {
        assertThat(jwtService.validateToken("not-a-jwt")).isFalse();
    }

    @Test
    void validateSecret_throwsInProdForPlaceholderSecret() {
        assertThatThrownBy(() -> JwtService.validateSecret(PLACEHOLDER_SECRET, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.jwt.secret");
    }

    @Test
    void validateSecret_throwsInProdForBlankSecret() {
        assertThatThrownBy(() -> JwtService.validateSecret("   ", true))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validateSecret_throwsInProdForNullSecret() {
        assertThatThrownBy(() -> JwtService.validateSecret(null, true))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validateSecret_allowsPlaceholderOutsideProd() {
        JwtService.validateSecret(PLACEHOLDER_SECRET, false);
    }

    @Test
    void validateSecret_allowsRealSecretInProd() {
        JwtService.validateSecret(SECRET, true);
    }

    @Test
    void constructor_rejectsPlaceholderWhenProdProfileActive() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new JwtService(PLACEHOLDER_SECRET, EXPIRATION_MS, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.jwt.secret");
    }

    @Test
    void constructor_allowsPlaceholderWhenDevProfileActive() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");

        JwtService devService = new JwtService(PLACEHOLDER_SECRET, EXPIRATION_MS, dev);
        String token = devService.generateToken(user());

        assertThat(devService.validateToken(token)).isTrue();
    }

    @Test
    void constructor_allowsRealSecretWhenProdProfileActive() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        JwtService prodService = new JwtService(SECRET, EXPIRATION_MS, prod);

        assertThat(prodService.validateToken(prodService.generateToken(user()))).isTrue();
    }
}
