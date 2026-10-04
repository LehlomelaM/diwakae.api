package co.za.diwakae.event;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.time.OffsetDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.relaxedResponseFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.requestFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.restdocs.request.RequestDocumentation.parameterWithName;
import static org.springframework.restdocs.request.RequestDocumentation.queryParameters;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ExtendWith(RestDocumentationExtension.class)
class EventControllerIntegrationTest {

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; validation errors join each field as `field: message`")
    };

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private String venueToken;
    private String userToken;
    private User venue;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        eventRepository.deleteAll();
        userRepository.deleteAll();

        venue = userRepository.save(User.builder()
                .email("venue@example.com")
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());

        venueToken = token(Role.VENUE, "venue@example.com");
        userToken = token(Role.USER, "user@example.com");
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    private String token(Role role, String email) {
        User user = User.builder().email(email).role(role).build();
        return jwtService.generateToken(user);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private Event event(String title, String eventDate) {
        Event event = new Event();
        event.setVenue(venue);
        event.setTitle(title);
        event.setLocation("Cape Town");
        event.setEventDate(OffsetDateTime.parse(eventDate));
        return event;
    }

    @Test
    void createEvent_returns400ForBlankTitle() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andDo(document("events-create-validation", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForBlankLocation() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\" \",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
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
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isUnauthorized())
                .andDo(document("events-create-unauthorized"));
    }

    @Test
    void createEvent_returns401ForInvalidToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createEvent_returns403ForUserToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isForbidden())
                .andDo(document("events-create-forbidden"));
    }

    @Test
    void createEvent_returnsCreatedEventForVenue() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"description\":\"An evening of live jazz.\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Live Jazz Night"))
                .andExpect(jsonPath("$.description").value("An evening of live jazz."))
                .andExpect(jsonPath("$.location").value("Cape Town"))
                .andExpect(jsonPath("$.eventDate").value("2026-10-01T19:00:00+02:00"))
                .andExpect(jsonPath("$.venueId").isNumber())
                .andExpect(jsonPath("$.venueEmail").value("venue@example.com"))
                .andDo(document("events-create-success",
                        requestFields(
                                fieldWithPath("title").description("Event title"),
                                fieldWithPath("description").description("Optional event description").optional(),
                                fieldWithPath("eventDate").description("ISO 8601 offset date-time; normalized to SAST `+02:00`"),
                                fieldWithPath("location").description("Event location")),
                        responseFields(
                                fieldWithPath("id").description("Auto-increment event identifier"),
                                fieldWithPath("title").description("Event title"),
                                fieldWithPath("description").description("Event description (may be null)").optional(),
                                fieldWithPath("eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("location").description("Event location"),
                                fieldWithPath("venueId").description("Identifier of the owning venue"),
                                fieldWithPath("venueEmail").description("Email of the owning venue"))));
    }

    @Test
    void createEvent_normalizesEventDateToSastOffset() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"location\":\"Cape Town\",\"eventDate\":\"2026-10-01T17:00:00Z\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventDate").value("2026-10-01T19:00:00+02:00"));
    }

    @Test
    void getEvents_returnsEventsSortedByEventDateAscending() throws Exception {
        eventRepository.save(event("Later Event", "2026-10-02T19:00:00+02:00"));
        eventRepository.save(event("Earlier Event", "2026-10-01T19:00:00+02:00"));

        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Earlier Event"))
                .andExpect(jsonPath("$.content[0].eventDate").value("2026-10-01T19:00:00+02:00"))
                .andExpect(jsonPath("$.content[1].title").value("Later Event"))
                .andExpect(jsonPath("$.content[1].eventDate").value("2026-10-02T19:00:00+02:00"))
                .andDo(document("events-list-success",
                        queryParameters(
                                parameterWithName("page").description("Zero-based page number (default 0)").optional(),
                                parameterWithName("size").description("Events per page (default 10)").optional()),
                        relaxedResponseFields(
                                fieldWithPath("content[].id").description("Auto-increment event identifier"),
                                fieldWithPath("content[].title").description("Event title"),
                                fieldWithPath("content[].description").description("Event description (may be null)").optional(),
                                fieldWithPath("content[].eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("content[].location").description("Event location"),
                                fieldWithPath("content[].venueId").description("Identifier of the owning venue"),
                                fieldWithPath("content[].venueEmail").description("Email of the owning venue"),
                                fieldWithPath("totalElements").description("Total number of events"),
                                fieldWithPath("totalPages").description("Total number of pages"),
                                fieldWithPath("number").description("Current zero-based page number"),
                                fieldWithPath("size").description("Page size"))));
    }
}