package co.za.diwakae.config;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("dev")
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
        return jwtService.generateToken(User.builder().id(1L).email(email).role(role).build());
    }

    @Test
    void getEvents_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk());
    }

    @Test
    void getEvents_withGenreIdIsReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/events").param("page", "0").param("size", "10").param("genreId", "1"))
                .andExpect(status().isOk());
    }

    @Test
    void getEventFilters_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/events/filters"))
                .andExpect(status().isOk());
    }

    @Test
    void getCities_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/cities"))
                .andExpect(status().isOk());
    }

    @Test
    void getGenres_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/api/genres"))
                .andExpect(status().isOk());
    }

    @Test
    void getMedia_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get(MediaProbeController.PATH))
                .andExpect(status().isOk())
                .andExpect(content().string("media-ok"));
    }

    @Test
    void postEventImage_returns401WithoutToken() throws Exception {
        mockMvc.perform(multipart("/api/events/1/images").file("file", "image".getBytes()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteEventImage_returns401WithoutToken() throws Exception {
        mockMvc.perform(delete("/api/events/1/images/2"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postEventImage_returns403ForNonVenueToken() throws Exception {
        mockMvc.perform(multipart("/api/events/1/images")
                        .file("file", "image".getBytes())
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteEventImage_returns403ForNonVenueToken() throws Exception {
        mockMvc.perform(delete("/api/events/1/images/2")
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void postEventImage_reachesMvcForVenueToken() throws Exception {
        // Security must let the venue through. The probe part has no JPEG/PNG content type, so the
        // event controller answers 415; the important part is that it is not the security layer's
        // empty-body 401/403.
        mockMvc.perform(multipart("/api/events/1/images")
                        .file("file", "image".getBytes())
                        .contentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA)
                        .header("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com")))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void deleteEventImage_reachesMvcForVenueToken() throws Exception {
        mockMvc.perform(delete("/api/events/1/images/2")
                        .header("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com")))
                .andExpect(status().isNotFound());
    }

    @Test
    void getActuatorHealth_isReachableWithoutToken() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void postCities_returns401WithoutToken() throws Exception {
        mockMvc.perform(post("/api/cities"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postGenres_returns401WithoutToken() throws Exception {
        mockMvc.perform(post("/api/genres"))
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

    @Test
    void preAuthorizedProbe_returns401WithoutToken() throws Exception {
        mockMvc.perform(get(MethodSecurityProbeController.PATH))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void preAuthorizedProbe_returns403ForWrongRole() throws Exception {
        // The URL rules let any authenticated user through (anyRequest().authenticated()).
        // The 403 can therefore only come from the @PreAuthorize on the probe method.
        mockMvc.perform(get(MethodSecurityProbeController.PATH)
                        .header("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void preAuthorizedProbe_isReachableWithRequiredRole() throws Exception {
        mockMvc.perform(get(MethodSecurityProbeController.PATH)
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isOk());
    }

    @Test
    void corsPreflight_fromAllowedOrigin_returnsAllowOriginHeader() throws Exception {
        mockMvc.perform(options("/api/events")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void corsPreflight_fromDisallowedOrigin_hasNoAllowOriginHeader() throws Exception {
        mockMvc.perform(options("/api/events")
                        .header("Origin", "http://evil.example.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void corsPreflight_fromLocalhostAnyPort_isAllowedInDevProfile() throws Exception {
        mockMvc.perform(options("/api/events")
                        .header("Origin", "http://localhost:54321")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                // The dev pattern echoes the concrete origin, never a "*" wildcard.
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:54321"));
    }

    @Test
    void corsPreflight_allowsDeleteFromAllowedOrigin() throws Exception {
        mockMvc.perform(options("/api/events/1/images/2")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "DELETE")
                        .header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("DELETE")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("Authorization")));
    }

    /**
     * Registers a test-only probe controller so method security can be asserted independently of
     * the endpoint annotations owned by other features. Nested {@code @TestConfiguration} is not
     * component-scanned, so it is only present in this test class's application context.
     */
    @TestConfiguration
    static class MethodSecurityProbeConfiguration {

        @Bean
        MethodSecurityProbeController methodSecurityProbeController() {
            return new MethodSecurityProbeController();
        }
    }

    /**
     * URL access rules place this probe behind {@code anyRequest().authenticated()}, so a valid
     * token of either role reaches the handler. The extra {@code ROLE_USER} requirement exists
     * only in the {@code @PreAuthorize} expression, which makes a wrong-role 403 proof that
     * {@code @EnableMethodSecurity} is active.
     */
    @RestController
    static class MethodSecurityProbeController {

        static final String PATH = "/api/test/method-security-probe";

        @GetMapping(PATH)
        @PreAuthorize("hasRole('USER')")
        String probe() {
            return "ok";
        }
    }

    /**
     * Test-only media handler proving {@code GET /media/**} is public. The real event-image
     * feature serves this path with a resource handler (dev) or nginx (prod), so there is no
     * production controller for this probe to collide with.
     */
    @TestConfiguration
    static class MediaProbeConfiguration {

        @Bean
        MediaProbeController mediaProbeController() {
            return new MediaProbeController();
        }
    }

    @RestController
    static class MediaProbeController {

        static final String PATH = "/media/security-probe.txt";

        @GetMapping(PATH)
        String media() {
            return "media-ok";
        }
    }
}
