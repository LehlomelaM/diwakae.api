package co.za.diwakae.auth;

import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationFilterTest {

    private static final String SECRET = "test-secret-key-at-least-32-bytes-long-1234567890";
    private static final long EXPIRATION_MS = 86_400_000L;

    private final JwtService jwtService = new JwtService(SECRET, EXPIRATION_MS, new MockEnvironment());
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService);

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicBoolean chainInvoked = new AtomicBoolean(false);
    private final FilterChain chain = (req, res) -> chainInvoked.set(true);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private String token(Role role, String email) {
        return jwtService.generateToken(User.builder().id(7L).email(email).role(role).build());
    }

    @Test
    void validToken_populatesSecurityContextWithTypedPrincipal() throws Exception {
        request.addHeader("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com"));

        filter.doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal())
                .isEqualTo(new AuthenticatedUser(7L, "venue@example.com", Role.VENUE));
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_VENUE");
        assertThat(chainInvoked).isTrue();
    }

    /**
     * RFC 6750 §2.1 defines the auth-scheme name as case-insensitive, so the scheme must not be
     * matched with a case-sensitive prefix test.
     */
    @ParameterizedTest
    @ValueSource(strings = {"bearer ", "BEARER ", "BeArEr "})
    void bearerScheme_isCaseInsensitive(String schemePrefix) throws Exception {
        request.addHeader("Authorization", schemePrefix + token(Role.VENUE, "venue@example.com"));

        filter.doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal())
                .isEqualTo(new AuthenticatedUser(7L, "venue@example.com", Role.VENUE));
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_VENUE");
        assertThat(chainInvoked).isTrue();
    }

    @Test
    void lowercaseBearerWithInvalidToken_leavesSecurityContextEmptyAndContinues() throws Exception {
        request.addHeader("Authorization", "bearer not-a-jwt");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chainInvoked).isTrue();
    }

    @Test
    void invalidToken_leavesSecurityContextEmpty() throws Exception {
        request.addHeader("Authorization", "Bearer not-a-jwt");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chainInvoked).isTrue();
    }

    @Test
    void missingToken_leavesSecurityContextEmpty() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chainInvoked).isTrue();
    }

    @Test
    void nonBearerAuthorizationHeader_leavesSecurityContextEmpty() throws Exception {
        request.addHeader("Authorization", token(Role.USER, "user@example.com"));

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chainInvoked).isTrue();
    }
}
