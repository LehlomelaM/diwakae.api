package co.za.diwakae.security;

import co.za.diwakae.enums.Role;
import co.za.diwakae.models.User;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "test-secret-key-at-least-32-bytes-long-1234567890";
    private static final long EXPIRATION_MS = 86_400_000L;

    private final JwtService jwtService = new JwtService(SECRET, EXPIRATION_MS);

    private User user() {
        return User.builder()
        .id(1L)
        .email("venue@example.com")
        .passwordHash("hashed")
        .role(Role.VENUE)
        .build();
    }

    @Test
    void generateToken_embedsEmailAsSubjectAndRoleAsClaim() {
        String token = jwtService.generateToken(user());

        assertThat(jwtService.extractEmail(token)).isEqualTo("venue@example.com");
        assertThat(jwtService.extractRole(token)).isEqualTo("VENUE");
    }

    @Test
    void validateToken_returnsTrueForValidToken() {
        String token = jwtService.generateToken(user());
        System.out.println("token = " + token);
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
        JwtService expired = new JwtService(SECRET, -1000L);
        String token = expired.generateToken(user());

        assertThat(expired.validateToken(token)).isFalse();
    }

    @Test
    void validateToken_returnsFalseForGarbageToken() {
        assertThat(jwtService.validateToken("not-a-jwt")).isFalse();
    }
}