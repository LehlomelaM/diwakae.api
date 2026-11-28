package co.za.diwakae.config;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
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

    /**
     * Clickjacking protection stays at the default {@code DENY} for ordinary responses; only the
     * H2 console path is relaxed to {@code SAMEORIGIN}.
     */
    @Test
    void getEvents_keepsDefaultDenyFrameOptions() throws Exception {
        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"));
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
    void postAuthVerify_isReachableWithoutToken() throws Exception {
        probeMvc().perform(post("/api/auth/verify")
                        .contentType(APPLICATION_JSON)
                        .content("{\"token\":\"raw-token\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    @Test
    void postAuthResend_isReachableWithoutToken() throws Exception {
        probeMvc().perform(post("/api/auth/resend")
                        .contentType(APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    @Test
    void postContact_isReachableWithoutToken() throws Exception {
        probeMvc().perform(post("/api/contact")
                        .contentType(APPLICATION_JSON)
                        .content("{\"category\":\"QUERY\",\"name\":\"A\",\"email\":\"a@example.com\",\"message\":\"hi\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    @Test
    void getSingleEventDetail_isReachableWithoutToken() throws Exception {
        probeMvc().perform(get("/api/events/42"))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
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

    /**
     * Single-event edit and delete. The URL rule must prove the caller is a VENUE before the
     * controller's {@code @PreAuthorize} is reached; ownership (this event belongs to this venue)
     * stays in EventService and is not a security-layer concern.
     */
    static Stream<Arguments> eventMutationRequests() {
        return Stream.of(
                arguments(HttpMethod.PATCH, "/api/events/1"),
                arguments(HttpMethod.DELETE, "/api/events/1"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("eventMutationRequests")
    void eventMutation_returns401WithoutToken(HttpMethod method, String path) throws Exception {
        probeMvc().perform(request(method, path))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("eventMutationRequests")
    void eventMutation_returns403ForNonVenueToken(HttpMethod method, String path) throws Exception {
        probeMvc().perform(request(method, path)
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("eventMutationRequests")
    void eventMutation_isReachableForVenueToken(HttpMethod method, String path) throws Exception {
        probeMvc().perform(request(method, path)
                        .header("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com")))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    @Test
    void getPublicVenue_isReachableWithoutToken() throws Exception {
        probeMvc().perform(get("/api/venues/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    @Test
    void getPublicVenueEvents_isReachableWithoutToken() throws Exception {
        probeMvc().perform(get("/api/venues/1/events"))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    /**
     * {@code *} matches exactly one segment, so the public {@code GET /api/venues/*} rule must not
     * reach the collection: the caller's own venue list stays VENUE-only.
     */
    @Test
    void getVenueCollection_returns401WithoutToken() throws Exception {
        probeMvc().perform(get("/api/venues"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * The venue surface that stays owner-only: create, the caller's own list, profile update, image
     * upload and image delete. Every one of them must remain VENUE-only.
     */
    static Stream<Arguments> venueRequests() {
        return Stream.of(
                arguments(HttpMethod.POST, "/api/venues"),
                arguments(HttpMethod.GET, "/api/venues"),
                arguments(HttpMethod.PATCH, "/api/venues/1"),
                arguments(HttpMethod.POST, "/api/venues/1/images"),
                arguments(HttpMethod.DELETE, "/api/venues/1/images/3"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("venueRequests")
    void venuesEndpoint_returns401WithoutToken(HttpMethod method, String path) throws Exception {
        probeMvc().perform(request(method, path))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("venueRequests")
    void venuesEndpoint_returns403ForNonVenueToken(HttpMethod method, String path) throws Exception {
        probeMvc().perform(request(method, path)
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("venueRequests")
    void venuesEndpoint_isReachableForVenueToken(HttpMethod method, String path) throws Exception {
        probeMvc().perform(request(method, path)
                        .header("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com")))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
    }

    /**
     * Photo reorder. The venue path is covered by {@code /api/venues/**}; the event path needs its
     * own rule so a logged-in non-venue cannot reorder another venue's photos.
     */
    static Stream<Arguments> imageReorderRequests() {
        return Stream.of(
                arguments("/api/venues/1/images/order"),
                arguments("/api/events/1/images/order"));
    }

    @ParameterizedTest(name = "PUT {0}")
    @MethodSource("imageReorderRequests")
    void imageReorder_returns401WithoutToken(String path) throws Exception {
        probeMvc().perform(put(path))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "PUT {0}")
    @MethodSource("imageReorderRequests")
    void imageReorder_returns403ForNonVenueToken(String path) throws Exception {
        probeMvc().perform(put(path)
                        .header("Authorization", "Bearer " + token(Role.USER, "user@example.com")))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "PUT {0}")
    @MethodSource("imageReorderRequests")
    void imageReorder_isReachableForVenueToken(String path) throws Exception {
        probeMvc().perform(put(path)
                        .header("Authorization", "Bearer " + token(Role.VENUE, "venue@example.com")))
                .andExpect(status().isOk())
                .andExpect(content().string(AnyPathProbeController.BODY));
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

    @Test
    void corsPreflight_allowsPatchFromAllowedOrigin() throws Exception {
        mockMvc.perform(options("/api/venues/1")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PATCH")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("PATCH")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("Content-Type")));
    }

    @Test
    void corsPreflight_allowsPutFromAllowedOrigin() throws Exception {
        mockMvc.perform(options("/api/venues/1/images/order")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PUT")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("PUT")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("Content-Type")));
    }

    /**
     * The real production security filter chain in front of a catch-all probe handler. A 200 proves
     * the URL rule permits the exact method and path; a 401 or 403 proves it does not. The shared
     * {@code mockMvc} above keeps exercising the real controllers; this one is used for endpoints
     * that diwakae-auth and diwakae-venue have not implemented yet.
     *
     * <p>The filter is looked up as {@code springSecurityFilterChain}: that is the {@code Filter}
     * bean Spring Security registers, while {@code SecurityConfig.securityFilterChain(...)} declares
     * a {@code SecurityFilterChain} under a different name. The probe stays out of the application
     * context on purpose — registering it there would give the shared {@code mockMvc} a handler for
     * every unmapped path and hide real 404s from the rest of this class.
     */
    private MockMvc probeMvc() {
        return MockMvcBuilders.standaloneSetup(new AnyPathProbeController())
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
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

    /**
     * Stand-in handler for endpoints that are specified but not implemented yet. It is registered
     * only in the standalone MockMvc built by {@link #probeMvc()}, so it never joins the
     * application's handler mappings and cannot collide with the real controllers once
     * diwakae-auth and diwakae-venue add them.
     */
    @RestController
    static class AnyPathProbeController {

        static final String BODY = "probe-ok";

        @RequestMapping(value = "/**",
                method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PATCH,
                        RequestMethod.PUT, RequestMethod.DELETE})
        String probe() {
            return BODY;
        }
    }
}
