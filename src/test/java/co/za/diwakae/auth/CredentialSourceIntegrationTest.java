package co.za.diwakae.auth;

import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Locks in the assumption that CSRF can be disabled: the API reads its credential only from the
 * {@code Authorization} header, never from a cookie or a query parameter. If a future change makes
 * a cookie authenticate a request, cookie-based browser requests become CSRF-able, so this test
 * must fail loudly rather than let that ship silently.
 */
@SpringBootTest
@ActiveProfiles("dev")
class CredentialSourceIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private String validToken() {
        return jwtService.generateToken(User.builder()
                .id(7L)
                .email("venue@example.com")
                .role(Role.VENUE)
                .build());
    }

    @Test
    void validTokenInACookie_doesNotAuthenticateAProtectedEndpoint() throws Exception {
        mockMvc.perform(get("/api/venues")
                        .cookie(new Cookie("access_token", validToken())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenInAQueryParameter_doesNotAuthenticateAProtectedEndpoint() throws Exception {
        mockMvc.perform(get("/api/venues")
                        .param("access_token", validToken()))
                .andExpect(status().isUnauthorized());
    }
}
