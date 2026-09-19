package co.za.diwakae.controllers;

import co.za.diwakae.enums.Role;
import co.za.diwakae.models.User;
import co.za.diwakae.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class EventControllerIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;

    private String venueToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        venueToken = token(Role.VENUE, "venue@example.com");
        userToken = token(Role.USER, "user@example.com");
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private String token(Role role, String email) {
        User user = User.builder().email(email).role(role).build();
        return jwtService.generateToken(user);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void createEvent_returns400ForBlankTitle() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00Z\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("title")));
    }

    @Test
    void createEvent_returns400ForBlankLocation() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\" \",\"eventDate\":\"2026-10-01T19:00:00Z\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("location")));
    }

    @Test
    void createEvent_returns400ForMissingEventDate() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("eventDate")));
    }

    @Test
    void createEvent_returns401ForMissingToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00Z\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createEvent_returns401ForInvalidToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00Z\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createEvent_returns403ForUserToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00Z\"}"))
                .andExpect(status().isForbidden());
    }
}