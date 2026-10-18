package co.za.diwakae.event;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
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
import org.springframework.restdocs.request.ParameterDescriptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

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

    /** All event dates are relative so the suite does not rot; 19:00 SAST keeps them deterministic. */
    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);
    private static final DateTimeFormatter SAST_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; validation errors join each field as `field: message`")
    };

    /** Field descriptors shared by every paginated feed response. */
    private static final FieldDescriptor[] EVENT_LIST_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("content[].id").description("Auto-increment event identifier"),
            fieldWithPath("content[].title").description("Event title"),
            fieldWithPath("content[].description").description("Event description (may be null)").optional(),
            fieldWithPath("content[].eventDate").description("Event date normalized to SAST `+02:00`"),
            fieldWithPath("content[].cityId").description("Identifier of the event city"),
            fieldWithPath("content[].cityName").description("Name of the event city"),
            fieldWithPath("content[].venueId").description("Identifier of the owning venue"),
            fieldWithPath("content[].venueEmail").description("Email of the owning venue"),
            fieldWithPath("content[].venueName").description("Display name of the owning venue (may be null)"),
            fieldWithPath("content[].genres").description("Ordered genres; position 1 is the main genre by convention"),
            fieldWithPath("content[].genres[].genreId").description("Genre identifier"),
            fieldWithPath("content[].genres[].genreName").description("Genre name"),
            fieldWithPath("content[].genres[].position").description("Display position; 1 is the main genre"),
            fieldWithPath("content[].mainGenre").description("Convenience copy of the position-1 genre; always present because every event has at least one genre"),
            fieldWithPath("content[].mainGenre.genreId").description("Main genre identifier").optional(),
            fieldWithPath("content[].mainGenre.genreName").description("Main genre name").optional(),
            fieldWithPath("content[].mainGenre.position").description("Always 1").optional(),
            fieldWithPath("totalElements").description("Total number of events matching the filter"),
            fieldWithPath("totalPages").description("Total number of pages in the filtered set"),
            fieldWithPath("number").description("Current zero-based page number"),
            fieldWithPath("size").description("Page size")
    };

    private static final ParameterDescriptor[] FEED_QUERY_PARAMETERS = new ParameterDescriptor[] {
            parameterWithName("page").description("Zero-based page number (default 0)").optional(),
            parameterWithName("size").description("Events per page (default 10, capped at 50)").optional(),
            parameterWithName("cityId").description("Optional `Long` city identifier; when present only events in that city are returned").optional(),
            parameterWithName("genreId").description("Optional `Long` genre identifier; when present only events carrying that genre are returned").optional(),
            parameterWithName("upcoming").description("When `true` (the default) only events on or after the current instant are returned; set `false` to include past events").optional()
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
    private GenreRepository genreRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    private String venueToken;
    private String userToken;
    private User venue;
    private City city;
    private Genre amapiano;
    private Genre house;
    private Genre kwaito;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        eventRepository.deleteAll();
        cityRepository.deleteAll();
        userRepository.deleteAll();
        genreRepository.deleteAll();

        venue = userRepository.save(User.builder()
                .email("venue@example.com")
                .name(VENUE_NAME)
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());

        city = cityRepository.save(City.builder().name("Cape Town").build());
        amapiano = genreRepository.save(Genre.builder().name("Amapiano").build());
        house = genreRepository.save(Genre.builder().name("House").build());
        kwaito = genreRepository.save(Genre.builder().name("Kwaito").build());

        // The JWT `uid` must equal the persisted venue row's id so EventService's PK lookup succeeds.
        venueToken = token(Role.VENUE, venue.getEmail(), venue.getId());
        userToken = token(Role.USER, "user@example.com", venue.getId());
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    private String token(Role role, String email, Long id) {
        User user = User.builder().id(id).email(email).role(role).build();
        return jwtService.generateToken(user);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private static OffsetDateTime at(long daysFromNow) {
        return OffsetDateTime.now(SAST).plusDays(daysFromNow)
                .withHour(19).withMinute(0).withSecond(0).withNano(0);
    }

    private static String iso(OffsetDateTime dateTime) {
        return dateTime.format(SAST_FORMATTER);
    }

    private Event event(String title, OffsetDateTime eventDate) {
        return event(title, eventDate, city);
    }

    private Event event(String title, OffsetDateTime eventDate, City eventCity) {
        Event event = new Event();
        event.setVenue(venue);
        event.setTitle(title);
        event.setCity(eventCity);
        event.setEventDate(eventDate);
        return event;
    }

    private Event withGenres(Event event, Genre... genres) {
        for (int i = 0; i < genres.length; i++) {
            event.getGenres().add(EventGenre.builder()
                    .event(event)
                    .genre(genres[i])
                    .position(i + 1)
                    .build());
        }
        return event;
    }

    @Test
    void createEvent_returns400ForBlankTitle() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"cityId\":" + city.getId() + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andDo(document("events-create-validation", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForTitleLongerThan255Characters() throws Exception {
        String longTitle = "x".repeat(256);
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + longTitle + "\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("title")))
                .andExpect(jsonPath("$.message").value(containsString("255")))
                .andDo(document("events-create-title-too-long", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForMissingCityId() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("cityId")));
    }

    @Test
    void createEvent_returns400ForMissingEventDate() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("eventDate")));
    }

    @Test
    void createEvent_returns400ForPastEventDate() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(-1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("eventDate must be in the future"))
                .andDo(document("events-create-past-date", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForUnknownCity() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":999999,\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":[" + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Unknown city")))
                .andDo(document("events-create-unknown-city", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForUnknownGenre() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":[999999]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Unknown genre")))
                .andDo(document("events-create-unknown-genre", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForDuplicateGenreIds() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "," + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Duplicate genre ids")))
                .andDo(document("events-create-duplicate-genres", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForMoreThanThreeGenres() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "," + house.getId() + "," + kwaito.getId() + "," + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("at most 3")))
                .andDo(document("events-create-too-many-genres", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns401ForMissingToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isUnauthorized())
                .andDo(document("events-create-unauthorized"));
    }

    @Test
    void createEvent_returns401ForInvalidToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createEvent_returns403ForUserToken() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isForbidden())
                .andDo(document("events-create-forbidden"));
    }

    @Test
    void createEvent_returnsCreatedEventForVenue() throws Exception {
        OffsetDateTime eventDate = at(1);
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"description\":\"An evening of live amapiano.\",\"cityId\":"
                                + city.getId() + ",\"eventDate\":\"" + iso(eventDate) + "\",\"genreIds\":["
                                + amapiano.getId() + "," + house.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Live Amapiano Night"))
                .andExpect(jsonPath("$.description").value("An evening of live amapiano."))
                .andExpect(jsonPath("$.cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.cityName").value("Cape Town"))
                .andExpect(jsonPath("$.eventDate").value(iso(eventDate)))
                .andExpect(jsonPath("$.venueId").value(venue.getId().intValue()))
                .andExpect(jsonPath("$.venueEmail").value("venue@example.com"))
                .andExpect(jsonPath("$.venueName").value(VENUE_NAME))
                .andExpect(jsonPath("$.genres.length()").value(2))
                .andExpect(jsonPath("$.genres[0].genreId").value(amapiano.getId().intValue()))
                .andExpect(jsonPath("$.genres[0].genreName").value("Amapiano"))
                .andExpect(jsonPath("$.genres[0].position").value(1))
                .andExpect(jsonPath("$.genres[1].genreId").value(house.getId().intValue()))
                .andExpect(jsonPath("$.genres[1].genreName").value("House"))
                .andExpect(jsonPath("$.genres[1].position").value(2))
                .andExpect(jsonPath("$.mainGenre.genreId").value(amapiano.getId().intValue()))
                .andExpect(jsonPath("$.mainGenre.position").value(1))
                .andDo(document("events-create-success",
                        requestFields(
                                fieldWithPath("title").description("Event title, at most 255 characters"),
                                fieldWithPath("description").description("Optional event description").optional(),
                                fieldWithPath("eventDate").description("ISO 8601 offset date-time; must be in the future, normalized to SAST `+02:00`"),
                                fieldWithPath("cityId").description("Identifier of the city where the event takes place"),
                                fieldWithPath("genreIds").description("Required ordered genre ids (1 to 3); position 1 is the main genre")),
                        responseFields(
                                fieldWithPath("id").description("Auto-increment event identifier"),
                                fieldWithPath("title").description("Event title"),
                                fieldWithPath("description").description("Event description (may be null)").optional(),
                                fieldWithPath("eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("cityId").description("Identifier of the event city"),
                                fieldWithPath("cityName").description("Name of the event city"),
                                fieldWithPath("venueId").description("Identifier of the owning venue"),
                                fieldWithPath("venueEmail").description("Email of the owning venue"),
                                fieldWithPath("venueName").description("Display name of the owning venue (may be null)"),
                                fieldWithPath("genres").description("Ordered genres; position 1 is the main genre by convention"),
                                fieldWithPath("genres[].genreId").description("Genre identifier"),
                                fieldWithPath("genres[].genreName").description("Genre name"),
                                fieldWithPath("genres[].position").description("Display position; 1 is the main genre"),
                                fieldWithPath("mainGenre").description("Convenience copy of the position-1 genre; always present because every event has at least one genre"),
                                fieldWithPath("mainGenre.genreId").description("Main genre identifier"),
                                fieldWithPath("mainGenre.genreName").description("Main genre name"),
                                fieldWithPath("mainGenre.position").description("Always 1"))));
    }

    @Test
    void createEvent_returns400ForMissingGenreIds() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("genreIds")))
                .andExpect(jsonPath("$.message").value(containsString("must contain at least 1 genre id")))
                .andDo(document("events-create-missing-genre", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns400ForEmptyGenreIds() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("genreIds")))
                .andExpect(jsonPath("$.message").value(containsString("must contain at least 1 genre id")));
    }

    @Test
    void createEvent_normalizesEventDateToSastOffset() throws Exception {
        OffsetDateTime sastDate = at(1);
        String utcDate = sastDate.withOffsetSameInstant(ZoneOffset.UTC).toInstant().toString();

        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"eventDate\":\"" + utcDate + "\",\"genreIds\":[" + amapiano.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventDate").value(iso(sastDate)));
    }

    @Test
    void getEvents_returnsEventsSortedByEventDateAscending() throws Exception {
        OffsetDateTime earlier = at(1);
        OffsetDateTime later = at(2);
        eventRepository.save(withGenres(event("Later Event", later), house));
        eventRepository.save(withGenres(event("Earlier Event", earlier), amapiano));

        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Earlier Event"))
                .andExpect(jsonPath("$.content[0].eventDate").value(iso(earlier)))
                .andExpect(jsonPath("$.content[0].cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.content[0].cityName").value("Cape Town"))
                .andExpect(jsonPath("$.content[0].venueName").value(VENUE_NAME))
                .andExpect(jsonPath("$.content[0].genres[0].genreName").value("Amapiano"))
                .andExpect(jsonPath("$.content[0].genres[0].position").value(1))
                .andExpect(jsonPath("$.content[0].mainGenre.genreId").value(amapiano.getId().intValue()))
                .andExpect(jsonPath("$.content[1].title").value("Later Event"))
                .andExpect(jsonPath("$.content[1].eventDate").value(iso(later)))
                .andExpect(jsonPath("$.content[1].genres[0].genreName").value("House"))
                .andDo(document("events-list-success",
                        queryParameters(FEED_QUERY_PARAMETERS),
                        relaxedResponseFields(EVENT_LIST_RESPONSE)));
    }

    @Test
    void getEvents_filtersByCityIdAndComputesTotalsOverFilteredSet() throws Exception {
        City durban = cityRepository.save(City.builder().name("Durban").build());
        eventRepository.save(withGenres(event("Cape Town One", at(1)), amapiano));
        eventRepository.save(withGenres(event("Cape Town Two", at(2)), amapiano));
        eventRepository.save(withGenres(event("Durban One", at(3), durban), house));
        eventRepository.save(withGenres(event("Durban Two", at(4), durban), house));

        mockMvc.perform(get("/api/events?page=0&size=1&cityId=" + durban.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Durban One"))
                .andExpect(jsonPath("$.content[0].cityId").value(durban.getId().intValue()))
                .andExpect(jsonPath("$.content[0].cityName").value("Durban"))
                .andExpect(jsonPath("$.content[0].genres[0].genreName").value("House"))
                .andDo(document("events-list-filtered-by-city",
                        queryParameters(FEED_QUERY_PARAMETERS),
                        relaxedResponseFields(EVENT_LIST_RESPONSE)));
    }

    @Test
    void getEvents_filtersByGenreIdAndComputesTotalsOverFilteredSet() throws Exception {
        eventRepository.save(withGenres(event("Amapiano Night", at(1)), amapiano));
        eventRepository.save(withGenres(event("Kwaito Night", at(2)), kwaito));

        mockMvc.perform(get("/api/events?page=0&size=10&genreId=" + amapiano.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Amapiano Night"))
                .andExpect(jsonPath("$.content[0].genres[0].genreId").value(amapiano.getId().intValue()))
                .andExpect(jsonPath("$.content[0].genres[0].position").value(1))
                .andExpect(jsonPath("$.content[0].mainGenre.genreName").value("Amapiano"))
                .andDo(document("events-list-filtered-by-genre",
                        queryParameters(FEED_QUERY_PARAMETERS),
                        relaxedResponseFields(EVENT_LIST_RESPONSE)));
    }

    @Test
    void getEvents_excludesPastEventsByDefaultAndIncludesFutureEvents() throws Exception {
        OffsetDateTime past = at(-2);
        OffsetDateTime future = at(2);
        eventRepository.save(event("Past Event", past));
        eventRepository.save(event("Future Event", future));

        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Future Event"))
                .andExpect(jsonPath("$.content[0].eventDate").value(iso(future)));
    }

    @Test
    void getEvents_withUpcomingFalseReturnsPastAndFutureEvents() throws Exception {
        OffsetDateTime past = at(-2);
        OffsetDateTime future = at(2);
        eventRepository.save(event("Past Event", past));
        eventRepository.save(event("Future Event", future));

        mockMvc.perform(get("/api/events?page=0&size=10&upcoming=false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Past Event"))
                .andExpect(jsonPath("$.content[0].eventDate").value(iso(past)))
                .andExpect(jsonPath("$.content[1].title").value("Future Event"))
                .andExpect(jsonPath("$.content[1].eventDate").value(iso(future)));
    }

    @Test
    void getEvents_capsRequestedSizeAtFifty() throws Exception {
        eventRepository.save(event("Future Event", at(2)));

        mockMvc.perform(get("/api/events?page=0&size=1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void getEvents_withUnknownCityIdReturnsEmptyPage() throws Exception {
        eventRepository.save(event("Cape Town One", at(1)));

        mockMvc.perform(get("/api/events?page=0&size=10&cityId=999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void getEvents_withUnknownGenreIdReturnsEmptyPage() throws Exception {
        eventRepository.save(withGenres(event("Amapiano Night", at(1)), amapiano));

        mockMvc.perform(get("/api/events?page=0&size=10&genreId=999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void getFilters_returnsGenresCitiesAndDateRange() throws Exception {
        OffsetDateTime earliest = at(-10);
        OffsetDateTime latest = at(10);
        eventRepository.save(withGenres(event("Amapiano Night", earliest), amapiano));
        eventRepository.save(withGenres(event("Kwaito Night", latest), kwaito));

        mockMvc.perform(get("/api/events/filters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres.length()").value(3))
                .andExpect(jsonPath("$.genres[0].name").value("Amapiano"))
                .andExpect(jsonPath("$.genres[1].name").value("House"))
                .andExpect(jsonPath("$.genres[2].name").value("Kwaito"))
                .andExpect(jsonPath("$.cities.length()").value(1))
                .andExpect(jsonPath("$.cities[0].name").value("Cape Town"))
                .andExpect(jsonPath("$.dateRange.from").value(iso(earliest)))
                .andExpect(jsonPath("$.dateRange.to").value(iso(latest)))
                .andDo(document("events-filters",
                        responseFields(
                                fieldWithPath("genres").description("All genres, sorted by name"),
                                fieldWithPath("genres[].id").description("Genre identifier"),
                                fieldWithPath("genres[].name").description("Genre name"),
                                fieldWithPath("cities").description("All cities, sorted by name"),
                                fieldWithPath("cities[].id").description("City identifier"),
                                fieldWithPath("cities[].name").description("City name"),
                                fieldWithPath("dateRange").description("Earliest/latest event dates over the full data set, or null when there are no events"),
                                fieldWithPath("dateRange.from").description("Earliest event date normalized to SAST `+02:00`"),
                                fieldWithPath("dateRange.to").description("Latest event date normalized to SAST `+02:00`"))));
    }

    @Test
    void getFilters_returnsNullDateRangeWhenThereAreNoEvents() throws Exception {
        mockMvc.perform(get("/api/events/filters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dateRange").doesNotExist());
    }
}
