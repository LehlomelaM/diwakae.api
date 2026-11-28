package co.za.diwakae.auth;

import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-secret-key-at-least-32-bytes-long-1234567890";
    private static final String PLACEHOLDER_SECRET = "change-me-32-bytes-minimum-secret-key-here";

    /**
     * Deliberately local rather than read from {@code app.jwt.expiration-ms}: these tests pass a
     * lifetime straight to the constructor and prove {@link JwtService} honours it. Mirroring the
     * current property keeps the arithmetic familiar without coupling the unit test to config.
     */
    private static final long EXPIRATION_MS = 7_200_000L;

    /**
     * Captured once per test (JUnit creates a new instance per method) and truncated to seconds
     * because the JWT format stores {@code iat}/{@code exp} as numeric seconds. Using the wall
     * clock avoids a fixed date silently ageing into an expired token.
     */
    private final Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);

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

    private static SecretKey key() {
        return Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
    }

    private static Claims claimsOf(String token) {
        return Jwts.parser()
                .verifyWith(key())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    @Test
    void generateToken_embedsEmailAsSubjectAndRoleAndUidAsClaims() {
        String token = jwtService.generateToken(user());

        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(1L, "venue@example.com", Role.VENUE));
    }

    @Test
    void generateToken_stampsTheSuppliedInstantAsIssuedAtAndExpiration() {
        String token = jwtService.generateToken(user(), issuedAt);

        Claims claims = claimsOf(token);

        assertThat(claims.getIssuedAt().toInstant()).isEqualTo(issuedAt);
        assertThat(claims.getExpiration().toInstant()).isEqualTo(issuedAt.plusMillis(EXPIRATION_MS));
    }

    @Test
    void generateToken_producesTheSameBytesAsThePreviousDateBasedBuilder() {
        String actual = jwtService.generateToken(user(), issuedAt);

        String expected = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), Role.VENUE.name())
                .claim(JwtClaim.UID.getKey(), 1L)
                .issuedAt(JwtClaimTimes.issuedAt(issuedAt))
                .expiration(JwtClaimTimes.expiration(issuedAt.plusMillis(EXPIRATION_MS)))
                .signWith(key())
                .compact();

        assertThat(actual).isEqualTo(expected);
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
        String token = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), Role.VENUE.name())
                .issuedAt(JwtClaimTimes.issuedAt(issuedAt))
                .expiration(JwtClaimTimes.expiration(issuedAt.plusMillis(EXPIRATION_MS)))
                .signWith(key())
                .compact();

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void parse_returnsEmptyWhenRoleClaimInvalid() {
        String token = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), "ADMIN")
                .claim(JwtClaim.UID.getKey(), 1L)
                .issuedAt(JwtClaimTimes.issuedAt(issuedAt))
                .expiration(JwtClaimTimes.expiration(issuedAt.plusMillis(EXPIRATION_MS)))
                .signWith(key())
                .compact();

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void parse_readsUidWhenSerializedAsString() {
        String token = Jwts.builder()
                .subject("venue@example.com")
                .claim(JwtClaim.ROLE.getKey(), Role.USER.name())
                .claim(JwtClaim.UID.getKey(), "42")
                .issuedAt(JwtClaimTimes.issuedAt(issuedAt))
                .expiration(JwtClaimTimes.expiration(issuedAt.plusMillis(EXPIRATION_MS)))
                .signWith(key())
                .compact();

        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(42L, "venue@example.com", Role.USER));
    }

    @Test
    void requireProdSecret_throwsForPlaceholderSecret() {
        assertThatThrownBy(() -> JwtService.requireProdSecret(PLACEHOLDER_SECRET))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.jwt.secret");
    }

    @Test
    void requireProdSecret_throwsForBlankSecret() {
        assertThatThrownBy(() -> JwtService.requireProdSecret("   "))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void requireProdSecret_throwsForNullSecret() {
        assertThatThrownBy(() -> JwtService.requireProdSecret(null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void requireProdSecret_allowsRealSecret() {
        assertThatCode(() -> JwtService.requireProdSecret(SECRET)).doesNotThrowAnyException();
    }

    @Test
    void allowDevSecret_allowsPlaceholder() {
        assertThatCode(() -> JwtService.allowDevSecret(PLACEHOLDER_SECRET)).doesNotThrowAnyException();
    }

    @Test
    void allowDevSecret_rejectsNull() {
        assertThatThrownBy(() -> JwtService.allowDevSecret(null))
                .isInstanceOf(NullPointerException.class);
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

        assertThat(devService.parse(devService.generateToken(user())))
                .contains(new AuthenticatedUser(1L, "venue@example.com", Role.VENUE));
    }

    @Test
    void constructor_allowsRealSecretWhenProdProfileActive() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        JwtService prodService = new JwtService(SECRET, EXPIRATION_MS, prod);

        assertThat(prodService.parse(prodService.generateToken(user())))
                .contains(new AuthenticatedUser(1L, "venue@example.com", Role.VENUE));
    }
}
