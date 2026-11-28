package co.za.diwakae.event;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.restdocs.payload.JsonFieldType;
import org.springframework.restdocs.request.ParameterDescriptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.relaxedResponseFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.requestFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.restdocs.request.RequestDocumentation.parameterWithName;
import static org.springframework.restdocs.request.RequestDocumentation.pathParameters;
import static org.springframework.restdocs.request.RequestDocumentation.partWithName;
import static org.springframework.restdocs.request.RequestDocumentation.queryParameters;
import static org.springframework.restdocs.request.RequestDocumentation.requestParts;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("dev")
@ExtendWith(RestDocumentationExtension.class)
class EventControllerIntegrationTest {

    private static final String VENUE_NAME = "The Venue";
    private static final long VENUE_PROFILE_ID = 500L;
    private static final long SECOND_VENUE_PROFILE_ID = 501L;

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

    /** Field descriptors for a single event response (detail, patch and my-events content). */
    private static final FieldDescriptor[] EVENT_RESPONSE_FIELDS = new FieldDescriptor[] {
            fieldWithPath("id").description("Auto-increment event identifier"),
            fieldWithPath("title").description("Event title"),
            fieldWithPath("description").description("Event description (may be null)").optional(),
            fieldWithPath("eventDate").description("Event date normalized to SAST `+02:00`"),
            fieldWithPath("cityId").description("Identifier of the event city"),
            fieldWithPath("cityName").description("Name of the event city"),
            fieldWithPath("venueId").description("Identifier of the owning venue page (`venue_profiles.id`), not the account id"),
            fieldWithPath("venueName").description("Public venue profile name; null when no venue summary is available").optional(),
            fieldWithPath("venueImageUrl").description("Relative URL of the venue profile's first image in card width; null when the venue has no image").optional(),
            fieldWithPath("genres").description("Ordered genres; position 1 is the main genre by convention"),
            fieldWithPath("genres[].genreId").description("Genre identifier"),
            fieldWithPath("genres[].genreName").description("Genre name"),
            fieldWithPath("genres[].position").description("Display position; 1 is the main genre"),
            fieldWithPath("mainGenre").description("The position-1 genre; always present because every event has at least one genre"),
            fieldWithPath("mainGenre.genreId").description("Main genre identifier"),
            fieldWithPath("mainGenre.genreName").description("Main genre name"),
            fieldWithPath("mainGenre.position").description("Always 1"),
            fieldWithPath("images").description("Venue-owned event images ordered by position (empty when none)"),
            fieldWithPath("images[].id").description("Auto-increment event-image identifier").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].position").description("Display position 1..3").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].width").description("Source image width after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].height").description("Source image height after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].variants").description("Encoded JPEG variants").optional().type(JsonFieldType.ARRAY),
            fieldWithPath("images[].variants[].size").description("Variant label").optional().type(JsonFieldType.STRING),
            fieldWithPath("images[].variants[].url").description("Relative variant URL").optional().type(JsonFieldType.STRING),
            fieldWithPath("images[].variants[].width").description("Actual variant width").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].variants[].height").description("Actual variant height").optional().type(JsonFieldType.NUMBER)
    };

    /** Field descriptors shared by every paginated feed response. */
    private static final FieldDescriptor[] EVENT_LIST_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("content[].id").description("Auto-increment event identifier"),
            fieldWithPath("content[].title").description("Event title"),
            fieldWithPath("content[].description").description("Event description (may be null)").optional(),
            fieldWithPath("content[].eventDate").description("Event date normalized to SAST `+02:00`"),
            fieldWithPath("content[].cityId").description("Identifier of the event city"),
            fieldWithPath("content[].cityName").description("Name of the event city"),
            fieldWithPath("content[].venueId").description("Identifier of the owning venue page (`venue_profiles.id`), not the account id"),
            fieldWithPath("content[].venueName").description("Public venue profile name; null when no venue summary is available").optional(),
            fieldWithPath("content[].venueImageUrl").description("Relative URL of the venue profile's first image in card width; null when the venue has no image").optional(),
            fieldWithPath("content[].genres").description("Ordered genres; position 1 is the main genre by convention"),
            fieldWithPath("content[].genres[].genreId").description("Genre identifier"),
            fieldWithPath("content[].genres[].genreName").description("Genre name"),
            fieldWithPath("content[].genres[].position").description("Display position; 1 is the main genre"),
            fieldWithPath("content[].mainGenre").description("Convenience copy of the position-1 genre; always present because every event has at least one genre"),
            fieldWithPath("content[].mainGenre.genreId").description("Main genre identifier").optional(),
            fieldWithPath("content[].mainGenre.genreName").description("Main genre name").optional(),
            fieldWithPath("content[].mainGenre.position").description("Always 1").optional(),
            fieldWithPath("content[].images").description("Venue-owned event images, ordered by position (empty when none)"),
            fieldWithPath("content[].images[].id").description("Auto-increment event-image identifier").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("content[].images[].position").description("Display position 1..3").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("content[].images[].width").description("Source image width after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("content[].images[].height").description("Source image height after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("content[].images[].variants").description("Encoded JPEG variants").optional().type(JsonFieldType.ARRAY),
            fieldWithPath("content[].images[].variants[].size").description("Variant label").optional().type(JsonFieldType.STRING),
            fieldWithPath("content[].images[].variants[].url").description("Relative variant URL").optional().type(JsonFieldType.STRING),
            fieldWithPath("content[].images[].variants[].width").description("Actual variant width").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("content[].images[].variants[].height").description("Actual variant height").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("totalElements").description("Total number of events matching the filter"),
            fieldWithPath("totalPages").description("Total number of pages in the filtered set"),
            fieldWithPath("number").description("Current zero-based page number"),
            fieldWithPath("size").description("Page size")
    };

    private static final FieldDescriptor[] EVENT_IMAGE_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("id").description("Auto-increment event-image identifier"),
            fieldWithPath("position").description("Display position 1..3; unique per event"),
            fieldWithPath("width").description("Width of the uploaded source image after EXIF orientation, before resizing"),
            fieldWithPath("height").description("Height of the uploaded source image after EXIF orientation, before resizing"),
            fieldWithPath("variants").description("Encoded JPEG variants, ordered card/medium/large"),
            fieldWithPath("variants[].size").description("Variant label: `card` (480), `medium` (960) or `large` (1600); a narrow source gets one `card` fallback"),
            fieldWithPath("variants[].url").description("Relative URL of the JPEG variant under the public media base"),
            fieldWithPath("variants[].width").description("Actual width of this variant in pixels"),
            fieldWithPath("variants[].height").description("Actual height of this variant in pixels")
    };

    private static final FieldDescriptor[] EVENT_IMAGE_ORDER_REQUEST = new FieldDescriptor[] {
            fieldWithPath("imageIds").description(
                    "Complete set of this event's image ids in the desired display order; "
                            + "the first id becomes position 1, the event's cover image")
    };

    private static final ParameterDescriptor[] FEED_QUERY_PARAMETERS = new ParameterDescriptor[] {
            parameterWithName("page").description("Zero-based page number (default 0)").optional(),
            parameterWithName("size").description("Events per page (default 10, must be between 1 and 100)").optional(),
            parameterWithName("cityId").description("Optional `Long` city identifier; when present only events in that city are returned").optional(),
            parameterWithName("genreId").description("Optional `Long` genre identifier; when present only events carrying that genre are returned").optional(),
            parameterWithName("upcoming").description("When `true` (the default) only events on or after the current instant are returned; set `false` to include past events").optional()
    };

    /**
     * Offline stand-in for the venue feature's provider. The real implementation belongs to
     * {@code diwakae-venue}; these tests only need deterministic summaries and ownership.
     */
    @TestConfiguration
    static class VenueProviderStubConfiguration {

        @Bean
        @Primary
        StubVenueSummaryProvider stubVenueSummaryProvider() {
            return new StubVenueSummaryProvider();
        }
    }

    static final class StubVenueSummaryProvider implements VenueSummaryProvider {

        private final Map<Long, VenueSummary> summaries = new ConcurrentHashMap<>();
        private final Map<Long, Long> owners = new ConcurrentHashMap<>();

        void reset() {
            summaries.clear();
            owners.clear();
        }

        void register(Long venueProfileId, Long userId, String name, String imageUrl) {
            owners.put(venueProfileId, userId);
            summaries.put(venueProfileId, new VenueSummary(name, imageUrl));
        }

        @Override
        public Map<Long, VenueSummary> summariesFor(Collection<Long> venueProfileIds) {
            if (venueProfileIds == null || venueProfileIds.isEmpty()) {
                return Map.of();
            }
            Map<Long, VenueSummary> found = new ConcurrentHashMap<>();
            venueProfileIds.forEach(id -> {
                VenueSummary summary = summaries.get(id);
                if (summary != null) {
                    found.put(id, summary);
                }
            });
            return Map.copyOf(found);
        }

        @Override
        public boolean isOwnedBy(Long venueProfileId, Long userId) {
            return venueProfileId != null && userId != null
                    && userId.equals(owners.get(venueProfileId));
        }
    }

    @TempDir
    static Path MEDIA_ROOT;

    @DynamicPropertySource
    static void mediaProperties(DynamicPropertyRegistry registry) {
        registry.add("app.media.root", () -> MEDIA_ROOT.toString());
        registry.add("app.media.public-base-url", () -> "/media");
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventImageRepository eventImageRepository;

    @Autowired
    private CityRepository cityRepository;

    @Autowired
    private GenreRepository genreRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private StubVenueSummaryProvider venueProvider;

    @MockitoSpyBean
    private ImageStorage imageStorage;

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
        eventImageRepository.deleteAll();
        eventRepository.deleteAll();
        clearMediaRoot();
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

        venueProvider.reset();
        venueProvider.register(VENUE_PROFILE_ID, venue.getId(), VENUE_NAME, null);
        venueProvider.register(SECOND_VENUE_PROFILE_ID, venue.getId(), "Second Venue", null);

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
        event.setVenueProfileId(VENUE_PROFILE_ID);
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

    private EventImage storedImage(Event event, short position) {
        return eventImageRepository.save(EventImage.builder()
                .event(event)
                .objectKey("events/" + event.getId() + "/" + UUID.randomUUID())
                .position(position)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build());
    }

    private static void clearMediaRoot() {
        if (MEDIA_ROOT == null || !Files.exists(MEDIA_ROOT)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(MEDIA_ROOT)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ex) {
                    throw new java.io.UncheckedIOException(ex);
                }
            });
        } catch (IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private static long storedVariantCount() throws IOException {
        if (!Files.exists(MEDIA_ROOT)) {
            return 0;
        }
        try (Stream<Path> paths = Files.walk(MEDIA_ROOT)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".jpg"))
                    .count();
        }
    }

    private static byte[] jpegImage(int width, int height) throws IOException {
        return image(width, height, "jpg", BufferedImage.TYPE_INT_RGB);
    }

    private static byte[] pngImage(int width, int height) throws IOException {
        return image(width, height, "png", BufferedImage.TYPE_INT_ARGB);
    }

    private static byte[] image(int width, int height, String format, int type) throws IOException {
        BufferedImage buffered = new BufferedImage(width, height, type);
        Graphics2D graphics = buffered.createGraphics();
        try {
            graphics.setColor(new Color(30, 120, 200, 180));
            graphics.fillRect(0, 0, width, height);
            graphics.setColor(Color.WHITE);
            graphics.fillOval(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(buffered, format, output);
        return output.toByteArray();
    }

    private MockMultipartFile imagePart(byte[] bytes, String contentType) {
        return new MockMultipartFile("file", "upload.bin", contentType, bytes);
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
    void createEvent_returns400ForDescriptionLongerThan5000Characters() throws Exception {
        String longDescription = "x".repeat(5001);
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"description\":\"" + longDescription
                                + "\",\"cityId\":" + city.getId() + ",\"venueId\":" + VENUE_PROFILE_ID
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("description")))
                .andExpect(jsonPath("$.message").value(containsString("5000")));
    }

    @Test
    void createEvent_returns400ForMissingCityId() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"venueId\":" + VENUE_PROFILE_ID + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("cityId")));
    }

    @Test
    void createEvent_returns400ForMissingEventDate() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"venueId\":" + VENUE_PROFILE_ID + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("eventDate")));
    }

    @Test
    void createEvent_returns400ForPastEventDate() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"venueId\":" + VENUE_PROFILE_ID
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
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":999999,\"venueId\":" + VENUE_PROFILE_ID + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":[" + amapiano.getId() + "]}"))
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
                                + ",\"venueId\":" + VENUE_PROFILE_ID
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
                                + ",\"venueId\":" + VENUE_PROFILE_ID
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
                                + ",\"venueId\":" + VENUE_PROFILE_ID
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
                                + city.getId() + ",\"venueId\":" + VENUE_PROFILE_ID
                                + ",\"eventDate\":\"" + iso(eventDate) + "\",\"genreIds\":["
                                + amapiano.getId() + "," + house.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Live Amapiano Night"))
                .andExpect(jsonPath("$.description").value("An evening of live amapiano."))
                .andExpect(jsonPath("$.cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.cityName").value("Cape Town"))
                .andExpect(jsonPath("$.eventDate").value(iso(eventDate)))
                .andExpect(jsonPath("$.venueId").value((int) VENUE_PROFILE_ID))
                .andExpect(jsonPath("$.venueEmail").doesNotExist())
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
                                fieldWithPath("description").description("Optional event description, at most 5000 characters").optional(),
                                fieldWithPath("eventDate").description("ISO 8601 offset date-time; must be in the future, normalized to SAST `+02:00`"),
                                fieldWithPath("cityId").description("Identifier of the city where the event takes place"),
                                fieldWithPath("venueId").description("Identifier of the caller's venue page (`venue_profiles.id`); the caller must own it"),
                                fieldWithPath("genreIds").description("Required ordered genre ids (1 to 3); position 1 is the main genre")),
                        responseFields(
                                fieldWithPath("id").description("Auto-increment event identifier"),
                                fieldWithPath("title").description("Event title"),
                                fieldWithPath("description").description("Event description (may be null)").optional(),
                                fieldWithPath("eventDate").description("Event date normalized to SAST `+02:00`"),
                                fieldWithPath("cityId").description("Identifier of the event city"),
                                fieldWithPath("cityName").description("Name of the event city"),
                                fieldWithPath("venueId").description("Identifier of the owning venue page (`venue_profiles.id`), not the account id"),
                                fieldWithPath("venueName").description("Public venue profile name; null when no venue summary is available").optional(),
                                fieldWithPath("venueImageUrl").description("Relative URL of the venue profile's first image in card width; null when the venue has no image").optional(),
                                fieldWithPath("genres").description("Ordered genres; position 1 is the main genre by convention"),
                                fieldWithPath("genres[].genreId").description("Genre identifier"),
                                fieldWithPath("genres[].genreName").description("Genre name"),
                                fieldWithPath("genres[].position").description("Display position; 1 is the main genre"),
                                fieldWithPath("mainGenre").description("Convenience copy of the position-1 genre; always present because every event has at least one genre"),
                                fieldWithPath("mainGenre.genreId").description("Main genre identifier"),
                                fieldWithPath("mainGenre.genreName").description("Main genre name"),
                                fieldWithPath("mainGenre.position").description("Always 1"),
                                fieldWithPath("images").description("Venue-owned event images; empty on creation"),
                                fieldWithPath("images[].id").description("Auto-increment event-image identifier").optional().type(JsonFieldType.NUMBER),
                                fieldWithPath("images[].position").description("Display position 1..3").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].width").description("Source image width after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].height").description("Source image height after EXIF orientation").optional().type(JsonFieldType.NUMBER),
                                fieldWithPath("images[].variants").description("Encoded JPEG variants").optional().type(JsonFieldType.ARRAY),
                                fieldWithPath("images[].variants[].size").description("Variant label").optional().type(JsonFieldType.STRING),
                                fieldWithPath("images[].variants[].url").description("Relative variant URL").optional().type(JsonFieldType.STRING),
                                fieldWithPath("images[].variants[].width").description("Actual variant width").optional().type(JsonFieldType.NUMBER),
                                fieldWithPath("images[].variants[].height").description("Actual variant height").optional().type(JsonFieldType.NUMBER))));
    }

    @Test
    void createEvent_returns400ForMissingVenueId() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("venueId")))
                .andDo(document("events-create-missing-venue", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createEvent_returns404ForAVenuePageTheCallerDoesNotOwn() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId()
                                + ",\"venueId\":999999,\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Venue not found"))
                .andDo(document("events-create-foreign-venue", responseFields(ERROR_RESPONSE)));

        assertThat(eventRepository.count()).isZero();
    }

    @Test
    void createEvent_returns400ForMissingGenreIds() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"venueId\":" + VENUE_PROFILE_ID + ",\"eventDate\":\"" + iso(at(1)) + "\"}"))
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
                                + ",\"venueId\":" + VENUE_PROFILE_ID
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
                        .content("{\"title\":\"Live Amapiano Night\",\"cityId\":" + city.getId() + ",\"venueId\":" + VENUE_PROFILE_ID + ",\"eventDate\":\"" + utcDate + "\",\"genreIds\":[" + amapiano.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventDate").value(iso(sastDate)));
    }

    @Test
    void uploadImage_happyPathStoresJpegVariantsAndReturnsTheImage() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        byte[] jpeg = jpegImage(2000, 1000);

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpeg, MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.position").value(1))
                .andExpect(jsonPath("$.width").value(2000))
                .andExpect(jsonPath("$.height").value(1000))
                .andExpect(jsonPath("$.variants.length()").value(3))
                .andExpect(jsonPath("$.variants[0].size").value("card"))
                .andExpect(jsonPath("$.variants[0].width").value(480))
                .andExpect(jsonPath("$.variants[0].height").value(240))
                .andExpect(jsonPath("$.variants[0].url").value(matchesPattern("/media/events/\\d+/[0-9a-f-]{36}-480\\.jpg")))
                .andExpect(jsonPath("$.variants[1].size").value("medium"))
                .andExpect(jsonPath("$.variants[1].width").value(960))
                .andExpect(jsonPath("$.variants[1].height").value(480))
                .andExpect(jsonPath("$.variants[2].size").value("large"))
                .andExpect(jsonPath("$.variants[2].width").value(1600))
                .andExpect(jsonPath("$.variants[2].height").value(800))
                .andDo(document("events-images-upload",
                        pathParameters(parameterWithName("eventId").description("Identifier of the event the image belongs to")),
                        requestParts(partWithName("file").description("JPEG or PNG image, at most 10MB and 25 megapixels")),
                        responseFields(EVENT_IMAGE_RESPONSE)));

        List<EventImage> stored = eventImageRepository.findAll();
        assertThat(stored).hasSize(1);
        EventImage image = stored.get(0);
        assertThat(image.getPosition()).isEqualTo((short) 1);
        assertThat(image.getWidth()).isEqualTo(2000);
        assertThat(image.getHeight()).isEqualTo(1000);
        assertThat(image.getObjectKey()).matches("events/\\d+/[0-9a-f-]{36}");

        for (int width : List.of(480, 960, 1600)) {
            Path variant = MEDIA_ROOT.resolve(image.getObjectKey() + "-" + width + ".jpg");
            assertThat(variant).exists();
            assertThat(variant.getFileName().toString()).matches("[0-9a-f-]{36}-" + width + "\\.jpg");
            byte[] bytes = Files.readAllBytes(variant);
            assertThat(bytes[0] & 0xFF).isEqualTo(0xFF);
            assertThat(bytes[1] & 0xFF).isEqualTo(0xD8);
            BufferedImage decoded = ImageIO.read(variant.toFile());
            assertThat(decoded).isNotNull();
            assertThat(decoded.getWidth()).isEqualTo(width);
        }
    }

    @Test
    void uploadImage_rejectsAFourthImageAndKeepsThreeRows() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        byte[] jpeg = jpegImage(600, 400);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                            .file(imagePart(jpeg, MediaType.IMAGE_JPEG_VALUE))
                            .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                    .andExpect(status().isOk());
        }
        long filesBeforeFourthUpload = storedVariantCount();

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpeg, MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("at most 3 images")));

        assertThat(eventImageRepository.count()).isEqualTo(3);
        assertThat(storedVariantCount()).isEqualTo(filesBeforeFourthUpload);
    }

    @Test
    void uploadImage_returns403ForAnotherVenue() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        User otherVenue = userRepository.save(User.builder()
                .email("other@example.com")
                .name("Other Venue")
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());
        String otherToken = token(Role.VENUE, otherVenue.getEmail(), otherVenue.getId());

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(600, 400), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherToken)))
                .andExpect(status().isForbidden());

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_returns403ForUserRole() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(600, 400), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isForbidden());

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_returns401WithoutAToken() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(600, 400), MediaType.IMAGE_JPEG_VALUE)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void uploadImage_returns404ForUnknownEvent() throws Exception {
        mockMvc.perform(multipart("/api/events/{eventId}/images", 999999L)
                        .file(imagePart(jpegImage(600, 400), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void uploadImage_returns415ForUnsupportedDeclaredType() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(600, 400), MediaType.IMAGE_GIF_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isUnsupportedMediaType());

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_returns415ForADecodableButUnsupportedFormat() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(image(100, 100, "gif", BufferedImage.TYPE_INT_RGB), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isUnsupportedMediaType());

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_returns400ForCorruptBytes() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart("this is not an image".getBytes(), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isBadRequest());

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_returns500WithoutInternalDetailWhenStorageFails() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        doThrow(new MediaStorageException("disk unavailable at /srv/secret", new IOException("boom")))
                .when(imageStorage).store(any(ImageNamespace.class), anyLong(), anyList());

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(600, 400), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Internal server error"));

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_acceptsPngAndReturnsAFlattenedJpegVariant() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(pngImage(300, 200), MediaType.IMAGE_PNG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.width").value(300))
                .andExpect(jsonPath("$.height").value(200))
                .andExpect(jsonPath("$.variants.length()").value(1))
                .andExpect(jsonPath("$.variants[0].size").value("card"))
                .andExpect(jsonPath("$.variants[0].width").value(300))
                .andExpect(jsonPath("$.variants[0].height").value(200));

        EventImage image = eventImageRepository.findAll().get(0);
        Path variant = MEDIA_ROOT.resolve(image.getObjectKey() + "-300.jpg");
        assertThat(variant).exists();
        BufferedImage decoded = ImageIO.read(variant.toFile());
        assertThat(decoded.getWidth()).isEqualTo(300);
        assertThat(decoded.getHeight()).isEqualTo(200);
    }

    @Test
    void mediaPathServesStoredVariantsWithAnImmutableCacheHeader() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());
        EventImage image = eventImageRepository.findAll().get(0);

        mockMvc.perform(get("/media/" + image.getObjectKey() + "-480.jpg"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("public")))
                .andExpect(header().string("Cache-Control", containsString("max-age=31536000")))
                .andExpect(header().string("Cache-Control", containsString("immutable")));
    }

    @Test
    void deleteImage_removesTheRowAndEveryVariantFile() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());

        EventImage image = eventImageRepository.findAll().get(0);
        List<Path> files = List.of(
                MEDIA_ROOT.resolve(image.getObjectKey() + "-480.jpg"),
                MEDIA_ROOT.resolve(image.getObjectKey() + "-960.jpg"));
        assertThat(files).allMatch(Files::exists);

        mockMvc.perform(delete("/api/events/{eventId}/images/{imageId}", saved.getId(), image.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNoContent())
                .andDo(document("events-images-delete",
                        pathParameters(
                                parameterWithName("eventId").description("Identifier of the event"),
                                parameterWithName("imageId").description("Identifier of the image to delete"))));

        assertThat(eventImageRepository.count()).isZero();
        assertThat(files).noneMatch(Files::exists);
    }

    @Test
    void deleteImage_succeedsAndKeepsTheRowDeletedWhenFileDeletionFails() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());
        EventImage image = eventImageRepository.findAll().get(0);

        doThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .when(imageStorage).deleteAll(anyString());

        mockMvc.perform(delete("/api/events/{eventId}/images/{imageId}", saved.getId(), image.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNoContent());

        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void deleteImage_returns403WhenTheCallerDoesNotOwnTheEvent() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());
        EventImage image = eventImageRepository.findAll().get(0);

        User otherVenue = userRepository.save(User.builder()
                .email("other@example.com")
                .name("Other Venue")
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());
        String otherToken = token(Role.VENUE, otherVenue.getEmail(), otherVenue.getId());

        mockMvc.perform(delete("/api/events/{eventId}/images/{imageId}", saved.getId(), image.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherToken)))
                .andExpect(status().isForbidden());

        assertThat(eventImageRepository.count()).isEqualTo(1);
    }

    @Test
    void deleteImage_fromTheMiddleRenumbersTheRemainingImagesTo1ToN() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        EventImage third = storedImage(saved, (short) 3);

        mockMvc.perform(delete("/api/events/{eventId}/images/{imageId}", saved.getId(), second.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNoContent());

        List<EventImage> remaining = eventImageRepository.findAll().stream()
                .sorted(Comparator.comparingInt(EventImage::getPosition))
                .toList();
        assertThat(remaining).extracting(EventImage::getId)
                .containsExactly(first.getId(), third.getId());
        assertThat(remaining).extracting(EventImage::getPosition)
                .containsExactly((short) 1, (short) 2);
    }

    @Test
    void deleteImage_ofPositionOnePromotesTheNextImageToPositionOne() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        EventImage third = storedImage(saved, (short) 3);

        mockMvc.perform(delete("/api/events/{eventId}/images/{imageId}", saved.getId(), first.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNoContent());

        List<EventImage> remaining = eventImageRepository.findAll().stream()
                .sorted(Comparator.comparingInt(EventImage::getPosition))
                .toList();
        assertThat(remaining).extracting(EventImage::getId)
                .containsExactly(second.getId(), third.getId());
        assertThat(remaining).extracting(EventImage::getPosition)
                .containsExactly((short) 1, (short) 2);
    }

    @Test
    void reorderImages_appliesTheExactOrderAndReturnsIt() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        EventImage third = storedImage(saved, (short) 3);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + third.getId() + "," + first.getId() + ","
                                + second.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images.length()").value(3))
                .andExpect(jsonPath("$.images[0].id").value(third.getId()))
                .andExpect(jsonPath("$.images[0].position").value(1))
                .andExpect(jsonPath("$.images[1].id").value(first.getId()))
                .andExpect(jsonPath("$.images[1].position").value(2))
                .andExpect(jsonPath("$.images[2].id").value(second.getId()))
                .andExpect(jsonPath("$.images[2].position").value(3))
                .andDo(document("events-image-reorder",
                        pathParameters(parameterWithName("eventId")
                                .description("Identifier of the event that owns the images")),
                        requestFields(EVENT_IMAGE_ORDER_REQUEST),
                        responseFields(EVENT_RESPONSE_FIELDS)));
    }

    @Test
    void reorderImages_allowsANoOpOrder() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        EventImage third = storedImage(saved, (short) 3);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "," + second.getId() + ","
                                + third.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images[0].id").value(first.getId()))
                .andExpect(jsonPath("$.images[0].position").value(1))
                .andExpect(jsonPath("$.images[1].id").value(second.getId()))
                .andExpect(jsonPath("$.images[2].id").value(third.getId()));

        assertThat(eventImageRepository.count()).isEqualTo(3);
    }

    @Test
    void reorderImages_rejectsDuplicates() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        storedImage(saved, (short) 3);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "," + first.getId() + ","
                                + second.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("duplicates")))
                .andDo(document("events-image-reorder-invalid",
                        pathParameters(parameterWithName("eventId")
                                .description("Identifier of the event that owns the images")),
                        responseFields(ERROR_RESPONSE)));
    }

    @Test
    void reorderImages_rejectsTheWrongCount() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        storedImage(saved, (short) 2);
        storedImage(saved, (short) 3);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("exactly")));
    }

    @Test
    void reorderImages_rejectsAnIdThatIsNotOneOfThisEventsPhotos() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        storedImage(saved, (short) 3);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "," + second.getId() + ",999999]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("this event")));
    }

    @Test
    void reorderImages_rejectsAnEmptyList() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        storedImage(saved, (short) 1);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("empty")));
    }

    @Test
    void reorderImages_returns404ForAnotherAccountsEvent() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        EventImage first = storedImage(saved, (short) 1);
        EventImage second = storedImage(saved, (short) 2);
        EventImage third = storedImage(saved, (short) 3);

        mockMvc.perform(put("/api/events/{eventId}/images/order", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherVenueToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + second.getId() + "," + first.getId() + ","
                                + third.getId() + "]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        assertThat(eventImageRepository.findAll()).hasSize(3);
    }

    @Test
    void getEvents_includesImagesWithRelativeUrlsAndDimensions() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/events?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].images.length()").value(1))
                .andExpect(jsonPath("$.content[0].images[0].position").value(1))
                .andExpect(jsonPath("$.content[0].images[0].width").value(1000))
                .andExpect(jsonPath("$.content[0].images[0].height").value(500))
                .andExpect(jsonPath("$.content[0].images[0].variants.length()").value(2))
                .andExpect(jsonPath("$.content[0].images[0].variants[0].size").value("card"))
                .andExpect(jsonPath("$.content[0].images[0].variants[0].width").value(480))
                .andExpect(jsonPath("$.content[0].images[0].variants[0].height").value(240))
                .andExpect(jsonPath("$.content[0].images[0].variants[0].url").value(matchesPattern("/media/events/\\d+/[0-9a-f-]{36}-480\\.jpg")))
                .andExpect(jsonPath("$.content[0].images[0].variants[1].size").value("medium"))
                .andExpect(jsonPath("$.content[0].images[0].variants[1].width").value(960))
                .andExpect(jsonPath("$.content[0].images[0].variants[1].height").value(480))
                .andExpect(jsonPath("$.content[0].images[0].variants[1].url").value(matchesPattern("/media/events/\\d+/[0-9a-f-]{36}-960\\.jpg")));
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
                .andExpect(jsonPath("$.content[0].venueId").value((int) VENUE_PROFILE_ID))
                .andExpect(jsonPath("$.content[0].venueEmail").doesNotExist())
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
        eventRepository.save(withGenres(event("Past Event", past), amapiano));
        eventRepository.save(withGenres(event("Future Event", future), amapiano));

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
        eventRepository.save(withGenres(event("Past Event", past), amapiano));
        eventRepository.save(withGenres(event("Future Event", future), amapiano));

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
    void getEvents_returns400WhenSizeExceedsOneHundred() throws Exception {
        mockMvc.perform(get("/api/events?page=0&size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("size must be between 1 and 100")))
                .andDo(document("events-list-invalid-size", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void getEvents_returns400WhenPageIsNegative() throws Exception {
        mockMvc.perform(get("/api/events?page=-1&size=10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("page must be 0 or greater")))
                .andDo(document("events-list-invalid-page", responseFields(ERROR_RESPONSE)));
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

    // ---------------------------------------------------------- event detail

    @Test
    void getEvent_returnsTheEventForAnAnonymousCaller() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Live Amapiano Night", at(2)), amapiano, house));

        mockMvc.perform(get("/api/events/{eventId}", saved.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(saved.getId().intValue()))
                .andExpect(jsonPath("$.title").value("Live Amapiano Night"))
                .andExpect(jsonPath("$.eventDate").value(iso(at(2))))
                .andExpect(jsonPath("$.cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.cityName").value("Cape Town"))
                .andExpect(jsonPath("$.venueId").value((int) VENUE_PROFILE_ID))
                .andExpect(jsonPath("$.venueName").value(VENUE_NAME))
                .andExpect(jsonPath("$.venueImageUrl").doesNotExist())
                .andExpect(jsonPath("$.genres.length()").value(2))
                .andExpect(jsonPath("$.mainGenre.genreName").value("Amapiano"))
                .andExpect(jsonPath("$.images.length()").value(0))
                .andDo(document("events-get-by-id",
                        pathParameters(parameterWithName("eventId").description("Identifier of the event")),
                        responseFields(EVENT_RESPONSE_FIELDS)));
    }

    @Test
    void getEvent_returns404ForAnUnknownId() throws Exception {
        mockMvc.perform(get("/api/events/{eventId}", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Event not found"))
                .andDo(document("events-get-by-id-not-found", responseFields(ERROR_RESPONSE)));
    }

    // ---------------------------------------------------------- event update

    @Test
    void patchEvent_updatesTheEventForTheOwner() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));
        OffsetDateTime newDate = at(5);

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"New Title\",\"description\":\"New details.\",\"eventDate\":\""
                                + iso(newDate) + "\",\"genreIds\":[" + kwaito.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(saved.getId().intValue()))
                .andExpect(jsonPath("$.title").value("New Title"))
                .andExpect(jsonPath("$.description").value("New details."))
                .andExpect(jsonPath("$.eventDate").value(iso(newDate)))
                .andExpect(jsonPath("$.cityId").value(city.getId().intValue()))
                .andExpect(jsonPath("$.genres.length()").value(1))
                .andExpect(jsonPath("$.genres[0].genreName").value("Kwaito"))
                .andExpect(jsonPath("$.mainGenre.genreName").value("Kwaito"))
                .andDo(document("events-patch",
                        pathParameters(parameterWithName("eventId").description("Identifier of the event")),
                        requestFields(
                                fieldWithPath("title").description("New title, at most 255 characters; omit or send null to keep the current value").optional(),
                                fieldWithPath("description").description("New description, at most 5000 characters; omit or send null to keep the current value").optional(),
                                fieldWithPath("eventDate").description("New ISO 8601 offset date-time; must be in the future, normalized to SAST `+02:00`").optional(),
                                fieldWithPath("cityId").description("Identifier of the new city").optional().type(JsonFieldType.NUMBER),
                                fieldWithPath("genreIds").description("Replacement ordered genre ids (1 to 3); position 1 is the main genre").optional()),
                        responseFields(EVENT_RESPONSE_FIELDS)));

        Event persisted = eventRepository.findById(saved.getId()).orElseThrow();
        assertThat(persisted.getTitle()).isEqualTo("New Title");
        assertThat(persisted.getDescription()).isEqualTo("New details.");
        assertThat(persisted.getEventDate().toInstant()).isEqualTo(newDate.toInstant());

        // The replacement genre links are only visible through a fresh request (the collection is
        // lazy and open-in-view is off).
        mockMvc.perform(get("/api/events/{eventId}", saved.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres.length()").value(1))
                .andExpect(jsonPath("$.genres[0].genreName").value("Kwaito"));
    }

    @Test
    void patchEvent_returns404ForAnotherVenueAndLeavesTheEventUnchanged() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherVenueToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hijacked\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Event not found"));

        assertThat(eventRepository.findById(saved.getId()).orElseThrow().getTitle()).isEqualTo("Old Title");
    }

    @Test
    void patchEvent_returns404ForAnUnknownId() throws Exception {
        mockMvc.perform(patch("/api/events/{eventId}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Nope\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void patchEvent_returns400ForAPastDate() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventDate\":\"" + iso(at(-1)) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("eventDate must be in the future"))
                .andDo(document("events-patch-validation", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void patchEvent_returns400ForAnUnknownCity() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cityId\":999999}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Unknown city")));
    }

    @Test
    void patchEvent_returns400ForABlankTitle() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("title")));
    }

    @Test
    void patchEvent_returns400ForDescriptionLongerThan5000Characters() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"" + "x".repeat(5001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("description")))
                .andExpect(jsonPath("$.message").value(containsString("5000")));
    }

    @Test
    void patchEvent_returns401WithoutAToken() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Nope\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void patchEvent_returns403ForUserRole() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Old Title", at(2)), amapiano));

        mockMvc.perform(patch("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Nope\"}"))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------- event delete

    @Test
    void deleteEvent_removesTheRowAndItsImageFiles() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());

        String objectKey = eventImageRepository.findAll().get(0).getObjectKey();
        List<Path> files = List.of(
                MEDIA_ROOT.resolve(objectKey + "-480.jpg"),
                MEDIA_ROOT.resolve(objectKey + "-960.jpg"));
        assertThat(files).allMatch(Files::exists);

        mockMvc.perform(delete("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNoContent())
                .andDo(document("events-delete",
                        pathParameters(parameterWithName("eventId").description("Identifier of the event to delete"))));

        assertThat(eventRepository.findById(saved.getId())).isEmpty();
        assertThat(eventImageRepository.count()).isZero();
        assertThat(files).noneMatch(Files::exists);
    }

    @Test
    void deleteEvent_returns204AndStaysDeletedWhenFileDeletionFails() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));
        mockMvc.perform(multipart("/api/events/{eventId}/images", saved.getId())
                        .file(imagePart(jpegImage(1000, 500), MediaType.IMAGE_JPEG_VALUE))
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isOk());

        doThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .when(imageStorage).deleteAll(anyString());

        mockMvc.perform(delete("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNoContent());

        assertThat(eventRepository.findById(saved.getId())).isEmpty();
        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void deleteEvent_returns404ForAnotherVenueAndKeepsTheEvent() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(delete("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherVenueToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        assertThat(eventRepository.findById(saved.getId())).isPresent();
    }

    @Test
    void deleteEvent_returns404ForAnUnknownId() throws Exception {
        mockMvc.perform(delete("/api/events/{eventId}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteEvent_returns401WithoutAToken() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(delete("/api/events/{eventId}", saved.getId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteEvent_returns403ForUserRole() throws Exception {
        Event saved = eventRepository.save(withGenres(event("Image Event", at(1)), amapiano));

        mockMvc.perform(delete("/api/events/{eventId}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------ venue page events

    @Test
    void createEvent_assignsTheEventToTheRequestedVenuePage() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, bearer(venueToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Second Venue Night\",\"cityId\":" + city.getId()
                                + ",\"venueId\":" + SECOND_VENUE_PROFILE_ID
                                + ",\"eventDate\":\"" + iso(at(1)) + "\",\"genreIds\":["
                                + amapiano.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueId").value((int) SECOND_VENUE_PROFILE_ID));

        mockMvc.perform(get("/api/venues/{venueId}/events?page=0&size=10", SECOND_VENUE_PROFILE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Second Venue Night"));

        mockMvc.perform(get("/api/venues/{venueId}/events?page=0&size=10", VENUE_PROFILE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void getVenueEvents_returnsOnlyThatVenuePagesEventsPaged() throws Exception {
        eventRepository.save(withGenres(event("First", at(1)), amapiano));
        eventRepository.save(withGenres(event("Second", at(2)), house));
        eventRepository.save(withGenres(event("Third", at(3)), kwaito));
        Event foreign = event("Foreign", at(4));
        foreign.setVenueProfileId(SECOND_VENUE_PROFILE_ID);
        eventRepository.save(withGenres(foreign, house));

        mockMvc.perform(get("/api/venues/{venueId}/events?page=0&size=2", VENUE_PROFILE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value("First"))
                .andExpect(jsonPath("$.content[1].title").value("Second"))
                .andExpect(jsonPath("$.content[0].venueId").value((int) VENUE_PROFILE_ID))
                .andDo(document("events-my-list",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page (`venue_profiles.id`)")),
                        queryParameters(
                                parameterWithName("page").description("Zero-based page number (default 0)").optional(),
                                parameterWithName("size").description("Events per page (default 10, must be between 1 and 100)").optional()),
                        relaxedResponseFields(EVENT_LIST_RESPONSE)));
    }

    @Test
    void getVenueEvents_includesPastEvents() throws Exception {
        eventRepository.save(withGenres(event("Past Event", at(-3)), amapiano));
        eventRepository.save(withGenres(event("Future Event", at(3)), amapiano));

        mockMvc.perform(get("/api/venues/{venueId}/events?page=0&size=10", VENUE_PROFILE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Past Event"))
                .andExpect(jsonPath("$.content[1].title").value("Future Event"));
    }

    @Test
    void getVenueEvents_returns400WhenSizeExceedsOneHundred() throws Exception {
        mockMvc.perform(get("/api/venues/{venueId}/events?page=0&size=101", VENUE_PROFILE_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("size must be between 1 and 100")));
    }

    /**
     * The venue page list is public. This needs the security chain to permit
     * {@code GET /api/venues/{venueId}/events}; the event feature cannot widen it.
     */
    @Test
    void getVenueEvents_isPublicEvenForAUserToken() throws Exception {
        eventRepository.save(withGenres(event("Public Event", at(1)), amapiano));

        mockMvc.perform(get("/api/venues/{venueId}/events", VENUE_PROFILE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/venues/{venueId}/events", VENUE_PROFILE_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    /** A second VENUE account, used by the ownership tests. */
    private String otherVenueToken() {
        User other = userRepository.save(User.builder()
                .email("other@example.com")
                .name("Other Venue")
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());
        return token(Role.VENUE, other.getEmail(), other.getId());
    }
}
