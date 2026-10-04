package co.za.diwakae.config;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class SecurityConfigTest {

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

    private String token(Role role, String email) {
        return jwtService.generateToken(User.builder().email(email).role(role).build());
    }

    @Test
    void publicEndpoint_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk());
    }

    @Test
    void getCities_isPermittedWithoutToken() throws Exception {
        // The /api/cities controller does not exist yet, so a permitted request resolves to 404.
        // Assert it is not rejected by security (401/403) rather than asserting a specific handler result.
        mockMvc.perform(get("/api/cities"))
                .andExpect(result -> assertThat(result.getResponse().getStatus())
                        .isNotEqualTo(HttpServletResponse.SC_UNAUTHORIZED)
                        .isNotEqualTo(HttpServletResponse.SC_FORBIDDEN));
    }

    @Test
    void postCities_returns401WithoutToken() throws Exception {
        mockMvc.perform(post("/api/cities"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_returns401WithoutToken() throws Exception {
        mockMvc.perform(post("/api/events"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postEvents_returns403ForNonVenueToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isForbidden());
    }
}
