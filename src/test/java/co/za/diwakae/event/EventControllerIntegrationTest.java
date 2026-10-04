package co.za.diwakae.event;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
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

    private static final String VENUE_NAME = "The Venue";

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
    private CityRepository cityRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private String venueToken;
    private String userToken;
    private User venue;
    private City city;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        eventRepository.deleteAll();
        cityRepository.deleteAll();
        userRepository.deleteAll();

        venue = userRepository.save(User.builder()
                .email("venue@example.com")
                .name(VENUE_NAME)
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());

        city = cityRepository.save(City.builder().name("Cape Town").build());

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
        return event(title, eventDate, city);
    }

    private Event event(String title, String eventDate, City eventCity) {
        Event event = new Event();
        event.setVenue(venue);
        event.setTitle(title);
        event.setCity(eventCity);
        event.setEventDate(OffsetDateTime.parse(eventDate));
        return event;
    }

    @Test
    void createEvent_returns400ForBlankTitle() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"cityId\":" + city.getId() + ",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andDo(document("events-create-validation", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForMissingCityId() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("cityId")));
    }

    @Test
    void createEvent_returns400ForMissingEventDate() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"cityId\":" + city.getId() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("eventDate")));
    }

    @Test
    void createEvent_returns400ForUnknownCity() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"cityId\":999999,\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Unknown city")))
                .andDo(document("events-create-unknown-city", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns401ForMissingToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isUnauthorized())
                .andDo(document("events-create-unauthorized"));
    }

    @Test
    void createEvent_returns401ForInvalidToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createEvent_returns403ForUserToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isForbidden())
                .andDo(document("events-create-forbidden"));
    }

    @Test
    void createEvent_returnsCreatedEventForVenue() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"description\":\"An evening of live jazz.\",\"cityId\":" + city.getId() + ",\"eventDate\":\"2026-10-01T19:00:00+02:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Live Jazz Night"))
                .andExpect(jsonPath("$.description").value("An evening of live jazz."))
                .andExpect(jsonPath("$.cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.cityName").value("Cape Town"))
                .andExpect(jsonPath("$.eventDate").value("2026-10-01T19:00:00+02:00"))
                .andExpect(jsonPath("$.venueId").isNumber())
                .andExpect(jsonPath("$.venueEmail").value("venue@example.com"))
                .andExpect(jsonPath("$.venueName").value(VENUE_NAME))
                .andDo(document("events-create-success",
                        requestFields(
                                fieldWithPath("title").description("Event title"),
                                fieldWithPath("description").description("Optional event description").optional(),
                                fieldWithPath("eventDate").description("ISO 8601 offset date-time; normalized to SAST `+02:00`"),
                                fieldWithPath("cityId").description("Identifier of the city where the event takes place")),
                        responseFields(
                                fieldWithPath("id").description("Auto-increment event identifier"),
                                fieldWithPath("title").description("Event title"),
                                fieldWithPath("description").description("Event description (may be null)").optional(),
                                fieldWithPath("eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("cityId").description("Identifier of the event city"),
                                fieldWithPath("cityName").description("Name of the event city"),
                                fieldWithPath("venueId").description("Identifier of the owning venue"),
                                fieldWithPath("venueEmail").description("Email of the owning venue"),
                                fieldWithPath("venueName").description("Display name of the owning venue (may be null)"))));
    }

    @Test
    void createEvent_normalizesEventDateToSastOffset() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Jazz Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"2026-10-01T17:00:00Z\"}"))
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
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Earlier Event"))
                .andExpect(jsonPath("$.content[0].eventDate").value("2026-10-01T19:00:00+02:00"))
                .andExpect(jsonPath("$.content[0].cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.content[0].cityName").value("Cape Town"))
                .andExpect(jsonPath("$.content[0].venueName").value(VENUE_NAME))
                .andExpect(jsonPath("$.content[1].title").value("Later Event"))
                .andExpect(jsonPath("$.content[1].eventDate").value("2026-10-02T19:00:00+02:00"))
                .andDo(document("events-list-success",
                        queryParameters(
                                parameterWithName("page").description("Zero-based page number (default 0)").optional(),
                                parameterWithName("size").description("Events per page (default 10)").optional(),
                                parameterWithName("cityId").description("Optional `Long` city identifier; when present only events in that city are returned").optional()),
                        relaxedResponseFields(
                                fieldWithPath("content[].id").description("Auto-increment event identifier"),
                                fieldWithPath("content[].title").description("Event title"),
                                fieldWithPath("content[].description").description("Event description (may be null)").optional(),
                                fieldWithPath("content[].eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("content[].cityId").description("Identifier of the event city"),
                                fieldWithPath("content[].cityName").description("Name of the event city"),
                                fieldWithPath("content[].venueId").description("Identifier of the owning venue"),
                                fieldWithPath("content[].venueEmail").description("Email of the owning venue"),
                                fieldWithPath("content[].venueName").description("Display name of the owning venue (may be null)"),
                                fieldWithPath("totalElements").description("Total number of events"),
                                fieldWithPath("totalPages").description("Total number of pages"),
                                fieldWithPath("number").description("Current zero-based page number"),
                                fieldWithPath("size").description("Page size"))));
    }

    @Test
    void getEvents_filtersByCityIdAndComputesTotalsOverFilteredSet() throws Exception {
        City durban = cityRepository.save(City.builder().name("Durban").build());
        eventRepository.save(event("Cape Town One", "2026-10-01T19:00:00+02:00"));
        eventRepository.save(event("Cape Town Two", "2026-10-02T19:00:00+02:00"));
        eventRepository.save(event("Durban One", "2026-10-03T19:00:00+02:00", durban));
        eventRepository.save(event("Durban Two", "2026-10-04T19:00:00+02:00", durban));

        mockMvc.perform(get("/api/events?page=0&size=1&cityId=" + durban.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Durban One"))
                .andExpect(jsonPath("$.content[0].cityId").value(durban.getId().intValue()))
                .andExpect(jsonPath("$.content[0].cityName").value("Durban"))
                .andDo(document("events-list-filtered-by-city",
                        queryParameters(
                                parameterWithName("page").description("Zero-based page number (default 0)").optional(),
                                parameterWithName("size").description("Events per page (default 10)").optional(),
                                parameterWithName("cityId").description("Optional `Long` city identifier; when present only events in that city are returned").optional()),
                        relaxedResponseFields(
                                fieldWithPath("content[].id").description("Auto-increment event identifier"),
                                fieldWithPath("content[].title").description("Event title"),
                                fieldWithPath("content[].description").description("Event description (may be null)").optional(),
                                fieldWithPath("content[].eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("content[].cityId").description("Identifier of the event city"),
                                fieldWithPath("content[].cityName").description("Name of the event city"),
                                fieldWithPath("content[].venueId").description("Identifier of the owning venue"),
                                fieldWithPath("content[].venueEmail").description("Email of the owning venue"),
                                fieldWithPath("content[].venueName").description("Display name of the owning venue (may be null)"),
                                fieldWithPath("totalElements").description("Total number of events matching the filter"),
                                fieldWithPath("totalPages").description("Total number of pages in the filtered set"),
                                fieldWithPath("number").description("Current zero-based page number"),
                                fieldWithPath("size").description("Page size"))));
    }

    @Test
    void getEvents_withUnknownCityIdReturnsEmptyPage() throws Exception {
        eventRepository.save(event("Cape Town One", "2026-10-01T19:00:00+02:00"));

        mockMvc.perform(get("/api/events?page=0&size=10&cityId=999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }
}
