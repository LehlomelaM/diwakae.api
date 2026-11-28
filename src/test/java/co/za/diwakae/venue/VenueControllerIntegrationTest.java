package co.za.diwakae.venue;

import co.za.diwakae.auth.JwtService;
import co.za.diwakae.event.VenueSummary;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.restdocs.payload.JsonFieldType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.requestFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.restdocs.request.RequestDocumentation.parameterWithName;
import static org.springframework.restdocs.request.RequestDocumentation.pathParameters;
import static org.springframework.restdocs.request.RequestDocumentation.partWithName;
import static org.springframework.restdocs.request.RequestDocumentation.requestParts;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("dev")
@ExtendWith(RestDocumentationExtension.class)
class VenueControllerIntegrationTest {

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; validation errors join each field as `field: message`")
    };

    private static final FieldDescriptor[] VENUE_PROFILE_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("id").description("Auto-increment venue-page identifier"),
            fieldWithPath("venueName").description("Public venue name"),
            fieldWithPath("contactPerson").description("Contact person for the venue"),
            fieldWithPath("phone").description("Contact phone number; empty when the venue omitted it"),
            fieldWithPath("streetAddress").description("Street address; empty when the venue omitted it"),
            fieldWithPath("suburb").description("Suburb; empty when the venue omitted it"),
            fieldWithPath("postalCode").description("Postal code; empty when the venue omitted it"),
            fieldWithPath("venueType").description("Venue type: a `VenueType` value such as `LIVE_MUSIC_VENUE` or `OTHER`"),
            fieldWithPath("description").description("Free-text venue description").optional().type(JsonFieldType.STRING),
            fieldWithPath("images").description("Venue images ordered by position; empty when none"),
            fieldWithPath("images[].id").description("Auto-increment venue-image identifier").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].position").description("Display position 1..3; unique per venue and gap-free").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].width").description("Source image width after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].height").description("Source image height after EXIF orientation").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].variants").description("Encoded JPEG variants").optional().type(JsonFieldType.ARRAY),
            fieldWithPath("images[].variants[].size").description("Variant label").optional().type(JsonFieldType.STRING),
            fieldWithPath("images[].variants[].url").description("Relative variant URL").optional().type(JsonFieldType.STRING),
            fieldWithPath("images[].variants[].width").description("Actual variant width").optional().type(JsonFieldType.NUMBER),
            fieldWithPath("images[].variants[].height").description("Actual variant height").optional().type(JsonFieldType.NUMBER)
    };

    private static final FieldDescriptor[] VENUE_PROFILE_REQUEST = new FieldDescriptor[] {
            fieldWithPath("venueName").description("Venue name, at most 255 characters; must not be blank when present").optional().type(JsonFieldType.STRING),
            fieldWithPath("contactPerson").description("Contact person, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("phone").description("Contact phone number, at most 64 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("streetAddress").description("Street address, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("suburb").description("Suburb, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("postalCode").description("Postal code, at most 16 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("venueType").description("Venue type; a `VenueType` value such as `LIVE_MUSIC_VENUE` or `OTHER`").optional().type(JsonFieldType.STRING),
            fieldWithPath("description").description("Free-text venue description, at most 5000 characters").optional().type(JsonFieldType.STRING)
    };

    private static final FieldDescriptor[] VENUE_CREATE_REQUEST = new FieldDescriptor[] {
            fieldWithPath("venueName").description("Public venue name, at most 255 characters and not blank; required"),
            fieldWithPath("contactPerson").description("Contact person, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("phone").description("Contact phone number, at most 64 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("streetAddress").description("Street address, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("suburb").description("Suburb, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("postalCode").description("Postal code, at most 16 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("venueType").description("Venue type; defaults to `OTHER` when omitted").optional().type(JsonFieldType.STRING),
            fieldWithPath("description").description("Free-text venue description, at most 5000 characters").optional().type(JsonFieldType.STRING)
    };

    private static final FieldDescriptor[] VENUE_IMAGE_ORDER_REQUEST = new FieldDescriptor[] {
            fieldWithPath("imageIds").description(
                    "Complete set of this venue page's image ids in the desired display order; "
                            + "the first id becomes position 1, the cover shown on event cards")
    };

    private static final FieldDescriptor[] VENUE_IMAGE_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("id").description("Auto-increment venue-image identifier"),
            fieldWithPath("position").description("Display position 1..3; unique per venue and gap-free"),
            fieldWithPath("width").description("Width of the uploaded source image after EXIF orientation, before resizing"),
            fieldWithPath("height").description("Height of the uploaded source image after EXIF orientation, before resizing"),
            fieldWithPath("variants").description("Encoded JPEG variants, ordered card/medium/large"),
            fieldWithPath("variants[].size").description("Variant label: `card` (480), `medium` (960) or `large` (1600); a narrow source gets one `card` fallback"),
            fieldWithPath("variants[].url").description("Relative URL of the JPEG variant under the public media base"),
            fieldWithPath("variants[].width").description("Actual width of this variant in pixels"),
            fieldWithPath("variants[].height").description("Actual height of this variant in pixels")
    };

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
    private VenueProfileRepository venueProfileRepository;

    @Autowired
    private VenueImageRepository venueImageRepository;

    @Autowired
    private VenueService venueService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        venueImageRepository.deleteAll();
        venueProfileRepository.deleteAll();
        clearMediaRoot();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    private User venueUser() {
        String suffix = UUID.randomUUID().toString();
        return userRepository.save(User.builder()
                .email("venue-" + suffix + "@example.com")
                .name("Account " + suffix)
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());
    }

    private User nonVenueUser() {
        String suffix = UUID.randomUUID().toString();
        return userRepository.save(User.builder()
                .email("user-" + suffix + "@example.com")
                .name("User " + suffix)
                .passwordHash(passwordEncoder.encode("secret123"))
                .role(Role.USER)
                .createdAt(Instant.now())
                .build());
    }

    private String token(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private VenueProfile profile(User owner, String name) {
        Instant now = Instant.now();
        return venueProfileRepository.save(new VenueProfile(
                owner.getId(),
                name,
                "Nomsa",
                "0115550100",
                "1 Main Road",
                "Braamfontein",
                "2001",
                VenueType.LIVE_MUSIC_VENUE,
                "Live music on weekends.",
                now,
                now));
    }

    private VenueProfile profile(User owner) {
        return profile(owner, "The Venue");
    }

    private VenueImage storedImage(VenueProfile profile, short position) {
        return venueImageRepository.save(VenueImage.create(
                profile,
                "venues/" + profile.getId() + "/" + UUID.randomUUID(),
                position,
                1000,
                500,
                Instant.now()));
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
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = buffered.createGraphics();
        try {
            graphics.setColor(Color.BLUE);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(buffered, "jpg", output);
        return output.toByteArray();
    }

    private static MockMultipartFile imagePart(byte[] bytes) {
        return new MockMultipartFile("file", "upload.bin", MediaType.IMAGE_JPEG_VALUE, bytes);
    }

    // ------------------------------------------------------------- create

    @Test
    void createVenue_returns201WithTheNewProfileAndSafeDefaults() throws Exception {
        User venue = venueUser();

        mockMvc.perform(post("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"New Venue\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.venueName").value("New Venue"))
                .andExpect(jsonPath("$.contactPerson").value("New Venue"))
                .andExpect(jsonPath("$.phone").value(""))
                .andExpect(jsonPath("$.streetAddress").value(""))
                .andExpect(jsonPath("$.suburb").value(""))
                .andExpect(jsonPath("$.postalCode").value(""))
                .andExpect(jsonPath("$.venueType").value("OTHER"))
                .andExpect(jsonPath("$.images").isEmpty())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andDo(document("venue-create",
                        requestFields(VENUE_CREATE_REQUEST),
                        responseFields(VENUE_PROFILE_RESPONSE)));
    }

    @Test
    void createVenue_createsSeveralVenuesForOneAccount() throws Exception {
        User venue = venueUser();

        mockMvc.perform(post("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"First Venue\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Second Venue\"}"))
                .andExpect(status().isCreated());

        assertThat(venueProfileRepository.findByUserIdOrderByIdAsc(venue.getId()))
                .extracting(VenueProfile::getVenueName)
                .containsExactly("First Venue", "Second Venue");
    }

    @Test
    void createVenue_requiresAVenueName() throws Exception {
        User venue = venueUser();

        mockMvc.perform(post("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("venueName")))
                .andDo(document("venue-create-missing-name",
                        responseFields(ERROR_RESPONSE)));
    }

    @Test
    void createVenue_returns401WithoutAToken() throws Exception {
        mockMvc.perform(post("/api/venues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"No Token\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createVenue_returns403ForANonVenueAccount() throws Exception {
        User user = nonVenueUser();

        mockMvc.perform(post("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Not Allowed\"}"))
                .andExpect(status().isForbidden());
    }

    // --------------------------------------------------------------- list

    @Test
    void listVenues_returnsOnlyTheCallersOwnVenues() throws Exception {
        User owner = venueUser();
        profile(owner, "Owner First");
        profile(owner, "Owner Second");
        profile(venueUser(), "Someone Else");

        mockMvc.perform(get("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].venueName").value("Owner First"))
                .andExpect(jsonPath("$[1].venueName").value("Owner Second"))
                .andDo(document("venue-list"));
    }

    @Test
    void listVenues_returns401WithoutAToken() throws Exception {
        mockMvc.perform(get("/api/venues"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listVenues_returns403ForANonVenueAccount() throws Exception {
        User user = nonVenueUser();

        mockMvc.perform(get("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(user)))
                .andExpect(status().isForbidden());
    }

    // -------------------------------------------------------------- public

    @Test
    void getPublicVenue_returnsThePageWithoutAuthentication() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner, "Public Venue");

        mockMvc.perform(get("/api/venues/{venueId}", profile.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(profile.getId()))
                .andExpect(jsonPath("$.venueName").value("Public Venue"))
                .andExpect(jsonPath("$.images").isEmpty())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andDo(document("venue-public-get",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page to read")),
                        responseFields(VENUE_PROFILE_RESPONSE)));
    }

    @Test
    void getPublicVenue_returns404ForAnUnknownId() throws Exception {
        User owner = venueUser();

        mockMvc.perform(get("/api/venues/{venueId}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Venue profile not found"))
                .andDo(document("venue-public-get-not-found",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page to read")),
                        responseFields(ERROR_RESPONSE)));
    }

    @Test
    void getPublicVenue_includesImagesOrderedByPosition() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner);
        Instant now = Instant.now();
        venueImageRepository.save(VenueImage.create(
                profile, "venues/" + profile.getId() + "/" + UUID.randomUUID(), (short) 1,
                1000, 500, now));
        venueImageRepository.save(VenueImage.create(
                profile, "venues/" + profile.getId() + "/" + UUID.randomUUID(), (short) 2,
                800, 400, now));

        mockMvc.perform(get("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].position").value(1))
                .andExpect(jsonPath("$.images[1].position").value(2));
    }

    // ------------------------------------------------------------- update

    @Test
    void patchVenue_updatesOnlyTheProvidedFields() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Renamed Venue\",\"phone\":\"0215550199\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueName").value("Renamed Venue"))
                .andExpect(jsonPath("$.phone").value("0215550199"))
                .andExpect(jsonPath("$.contactPerson").value("Nomsa"))
                .andExpect(jsonPath("$.streetAddress").value("1 Main Road"))
                .andExpect(jsonPath("$.venueType").value("LIVE_MUSIC_VENUE"))
                .andDo(document("venue-profile-patch",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page to update")),
                        requestFields(VENUE_PROFILE_REQUEST),
                        responseFields(VENUE_PROFILE_RESPONSE)));
    }

    @Test
    void patchVenue_ignoresANonOwnerIdInTheBody() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        User other = venueUser();

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Still Mine\",\"userId\":" + other.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(profile.getId()))
                .andExpect(jsonPath("$.venueName").value("Still Mine"));

        assertThat(venueProfileRepository.findById(profile.getId()))
                .get()
                .extracting(VenueProfile::getUserId)
                .isEqualTo(venue.getId());
    }

    @Test
    void patchVenue_acceptsVenueTypeOther() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueType\":\"OTHER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueType").value("OTHER"));
    }

    @Test
    void patchVenue_rejectsTheRemovedConferenceCentreType() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueType\":\"CONFERENCE_CENTRE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void patchVenue_rejectsABlankRequiredField() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("venueName")));
    }

    @Test
    void patchVenue_rejectsAFieldLongerThanItsColumn() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"" + "x".repeat(256) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("venueName")));
    }

    @Test
    void patchVenue_rejectsADescriptionOneCharacterOverTheLimit() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"" + "y".repeat(5001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").value(containsString("description")))
                .andExpect(jsonPath("$.message").value(containsString("5000")))
                .andDo(document("venue-description-too-long",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page to update")),
                        responseFields(ERROR_RESPONSE)));

        assertThat(venueProfileRepository.findById(profile.getId()))
                .get()
                .extracting(VenueProfile::getDescription)
                .isEqualTo("Live music on weekends.");
    }

    @Test
    void patchVenue_acceptsADescriptionOfExactlyFiveThousandCharacters() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        String description = "y".repeat(5000);

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"" + description + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(description));

        assertThat(venueProfileRepository.findById(profile.getId()))
                .get()
                .extracting(VenueProfile::getDescription)
                .isEqualTo(description);
    }

    @Test
    void createVenue_rejectsADescriptionOneCharacterOverTheLimit() throws Exception {
        User venue = venueUser();

        mockMvc.perform(post("/api/venues")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Big Description\",\"description\":\""
                                + "y".repeat(5001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(containsString("description")))
                .andExpect(jsonPath("$.message").value(containsString("5000")));

        assertThat(venueProfileRepository.findByUserIdOrderByIdAsc(venue.getId())).isEmpty();
    }

    @Test
    void patchVenue_returns404ForAnotherAccountsVenue() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner, "Owner Venue");
        User other = venueUser();

        mockMvc.perform(patch("/api/venues/{venueId}", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Hijacked\"}"))
                .andExpect(status().isNotFound())
                .andDo(document("venue-patch-not-found",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page to update")),
                        responseFields(ERROR_RESPONSE)));

        assertThat(venueProfileRepository.findById(profile.getId()))
                .get()
                .extracting(VenueProfile::getVenueName)
                .isEqualTo("Owner Venue");
    }

    @Test
    void patchVenue_returns404ForAnUnknownVenue() throws Exception {
        User venue = venueUser();

        mockMvc.perform(patch("/api/venues/{venueId}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Missing\"}"))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------- images

    @Test
    void uploadImage_returns201AndStoresJpegVariantsUnderTheVenuePrefix() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                        .file(imagePart(jpegImage(2000, 1000)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.position").value(1))
                .andExpect(jsonPath("$.width").value(2000))
                .andExpect(jsonPath("$.height").value(1000))
                .andExpect(jsonPath("$.variants.length()").value(3))
                .andExpect(jsonPath("$.variants[0].size").value("card"))
                .andExpect(jsonPath("$.variants[0].width").value(480))
                .andExpect(jsonPath("$.variants[0].url")
                        .value(org.hamcrest.Matchers.matchesPattern(
                                "/media/venues/" + profile.getId() + "/[0-9a-f-]{36}-480\\.jpg")))
                .andDo(document("venue-image-upload",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page that owns the image")),
                        requestParts(partWithName("file").description("JPEG or PNG image, at most 10MB and 40 megapixels")),
                        responseFields(VENUE_IMAGE_RESPONSE)));

        List<VenueImage> stored = venueImageRepository.findAll();
        assertThat(stored).hasSize(1);
        VenueImage image = stored.getFirst();
        assertThat(image.getObjectKey())
                .matches("venues/" + profile.getId() + "/[0-9a-f-]{36}");
        for (int width : List.of(480, 960, 1600)) {
            assertThat(MEDIA_ROOT.resolve(image.getObjectKey() + "-" + width + ".jpg")).exists();
        }
    }

    @Test
    void uploadImage_rejectsAFourthImageWith409AndKeepsThreeRows() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        byte[] jpeg = jpegImage(600, 400);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                            .file(imagePart(jpeg))
                            .header(HttpHeaders.AUTHORIZATION, token(venue)))
                    .andExpect(status().isCreated());
        }
        long filesBeforeFourth = storedVariantCount();

        mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                        .file(imagePart(jpeg))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("at most 3 images")))
                .andDo(document("venue-image-limit",
                        responseFields(ERROR_RESPONSE)));

        assertThat(venueImageRepository.count()).isEqualTo(3);
        assertThat(storedVariantCount()).isEqualTo(filesBeforeFourth);
    }

    @Test
    void uploadImage_returns415ForAnUnsupportedDeclaredType() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                        .file(new MockMultipartFile(
                                "file", "upload.gif", MediaType.IMAGE_GIF_VALUE, jpegImage(600, 400)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isUnsupportedMediaType())
                .andDo(document("venue-image-rejected",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page that owns the image")),
                        requestParts(partWithName("file")
                                .description("JPEG or PNG image, at most 10MB and 40 megapixels")),
                        responseFields(ERROR_RESPONSE)));

        assertThat(venueImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_threeOnOneVenueDoNotBlockAnotherVenueOfTheSameAccount() throws Exception {
        User venue = venueUser();
        VenueProfile first = profile(venue, "First Venue");
        VenueProfile second = profile(venue, "Second Venue");
        byte[] jpeg = jpegImage(600, 400);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/api/venues/{venueId}/images", first.getId())
                            .file(imagePart(jpeg))
                            .header(HttpHeaders.AUTHORIZATION, token(venue)))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(multipart("/api/venues/{venueId}/images", second.getId())
                        .file(imagePart(jpeg))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.position").value(1));
    }

    @Test
    void uploadImage_returns404ForAnotherAccountsVenue() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner);
        User other = venueUser();

        mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                        .file(imagePart(jpegImage(600, 400)))
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_returns404ForAnUnknownVenue() throws Exception {
        User venue = venueUser();

        mockMvc.perform(multipart("/api/venues/{venueId}/images", 999999L)
                        .file(imagePart(jpegImage(600, 400)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.count()).isZero();
    }

    @Test
    void deleteImage_removesTheRowAndEveryVariantFile() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                        .file(imagePart(jpegImage(1000, 500)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isCreated());
        VenueImage image = venueImageRepository.findAll().getFirst();
        List<Path> files = List.of(
                MEDIA_ROOT.resolve(image.getObjectKey() + "-480.jpg"),
                MEDIA_ROOT.resolve(image.getObjectKey() + "-960.jpg"));
        assertThat(files).allMatch(Files::exists);

        mockMvc.perform(delete("/api/venues/{venueId}/images/{imageId}", profile.getId(), image.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNoContent());

        assertThat(venueImageRepository.count()).isZero();
        assertThat(files).noneMatch(Files::exists);
    }

    @Test
    void deleteImage_returns404ForAnotherAccountsVenueAndLeavesItUntouched() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner);
        mockMvc.perform(multipart("/api/venues/{venueId}/images", profile.getId())
                        .file(imagePart(jpegImage(1000, 500)))
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isCreated());
        VenueImage image = venueImageRepository.findAll().getFirst();

        User other = venueUser();

        mockMvc.perform(delete("/api/venues/{venueId}/images/{imageId}", profile.getId(), image.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.count()).isEqualTo(1);
        assertThat(MEDIA_ROOT.resolve(image.getObjectKey() + "-480.jpg")).exists();
    }

    @Test
    void deleteImage_returns404ForAnImageOnAnotherVenueOfTheSameAccount() throws Exception {
        User venue = venueUser();
        VenueProfile first = profile(venue, "First Venue");
        VenueProfile second = profile(venue, "Second Venue");
        mockMvc.perform(multipart("/api/venues/{venueId}/images", first.getId())
                        .file(imagePart(jpegImage(1000, 500)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isCreated());
        VenueImage image = venueImageRepository.findAll().getFirst();

        mockMvc.perform(delete("/api/venues/{venueId}/images/{imageId}", second.getId(), image.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.count()).isEqualTo(1);
    }

    @Test
    void deleteImage_returns404ForAnUnknownImage() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(delete("/api/venues/{venueId}/images/{imageId}", profile.getId(), 999999L)
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------- delete order

    @Test
    void deleteImage_fromTheMiddleRenumbersTheRemainingImagesTo1ToN() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage first = storedImage(profile, (short) 1);
        VenueImage second = storedImage(profile, (short) 2);
        VenueImage third = storedImage(profile, (short) 3);

        mockMvc.perform(delete("/api/venues/{venueId}/images/{imageId}", profile.getId(), second.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNoContent())
                .andDo(document("venue-image-delete",
                        pathParameters(
                                parameterWithName("venueId")
                                        .description("Identifier of the venue page that owns the image"),
                                parameterWithName("imageId")
                                        .description("Identifier of the venue image to delete"))));

        List<VenueImage> remaining = venueImageRepository.findAll().stream()
                .sorted(Comparator.comparingInt(VenueImage::getPosition))
                .toList();
        assertThat(remaining).extracting(VenueImage::getId)
                .containsExactly(first.getId(), third.getId());
        assertThat(remaining).extracting(VenueImage::getPosition)
                .containsExactly((short) 1, (short) 2);

        mockMvc.perform(get("/api/venues/{venueId}", profile.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].id").value(first.getId()))
                .andExpect(jsonPath("$.images[0].position").value(1))
                .andExpect(jsonPath("$.images[1].id").value(third.getId()))
                .andExpect(jsonPath("$.images[1].position").value(2))
                .andDo(document("venue-image-delete-renumbered",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page whose remaining images were renumbered")),
                        responseFields(VENUE_PROFILE_RESPONSE)));
    }

    @Test
    void deleteImage_ofPositionOnePromotesTheNextImageToPositionOne() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage first = storedImage(profile, (short) 1);
        VenueImage second = storedImage(profile, (short) 2);
        VenueImage third = storedImage(profile, (short) 3);

        mockMvc.perform(delete("/api/venues/{venueId}/images/{imageId}", profile.getId(), first.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNoContent());

        List<VenueImage> remaining = venueImageRepository.findAll().stream()
                .sorted(Comparator.comparingInt(VenueImage::getPosition))
                .toList();
        assertThat(remaining).extracting(VenueImage::getId)
                .containsExactly(second.getId(), third.getId());
        assertThat(remaining).extracting(VenueImage::getPosition)
                .containsExactly((short) 1, (short) 2);
    }

    // ------------------------------------------------------------- reorder

    @Test
    void reorderImages_appliesTheExactOrderAndMakesTheFirstImageTheCover() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage first = storedImage(profile, (short) 1);
        VenueImage second = storedImage(profile, (short) 2);
        VenueImage third = storedImage(profile, (short) 3);

        mockMvc.perform(put("/api/venues/{venueId}/images/order", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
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
                .andDo(document("venue-image-reorder",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page that owns the images")),
                        requestFields(VENUE_IMAGE_ORDER_REQUEST),
                        responseFields(VENUE_PROFILE_RESPONSE)));

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(profile.getId()));
        assertThat(summaries.get(profile.getId()).imageUrl())
                .isEqualTo("/media/" + third.getObjectKey() + "-480.jpg");
    }

    @Test
    void reorderImages_rejectsDuplicates() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage first = storedImage(profile, (short) 1);
        VenueImage second = storedImage(profile, (short) 2);
        VenueImage third = storedImage(profile, (short) 3);

        mockMvc.perform(put("/api/venues/{venueId}/images/order", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "," + first.getId() + ","
                                + second.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("duplicates")))
                .andDo(document("venue-image-reorder-invalid",
                        pathParameters(parameterWithName("venueId")
                                .description("Identifier of the venue page that owns the images")),
                        responseFields(ERROR_RESPONSE)));

        assertThat(venueImageRepository.findById(third.getId())).isPresent();
    }

    @Test
    void reorderImages_rejectsTheWrongCount() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage first = storedImage(profile, (short) 1);
        storedImage(profile, (short) 2);
        storedImage(profile, (short) 3);

        mockMvc.perform(put("/api/venues/{venueId}/images/order", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("exactly")));
    }

    @Test
    void reorderImages_rejectsAnIdThatIsNotOneOfThisVenuesPhotos() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage first = storedImage(profile, (short) 1);
        VenueImage second = storedImage(profile, (short) 2);
        storedImage(profile, (short) 3);

        mockMvc.perform(put("/api/venues/{venueId}/images/order", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + first.getId() + "," + second.getId() + ",999999]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("this venue")));
    }

    @Test
    void reorderImages_rejectsAnEmptyList() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        storedImage(profile, (short) 1);

        mockMvc.perform(put("/api/venues/{venueId}/images/order", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("empty")));
    }

    @Test
    void reorderImages_returns404ForAnotherAccountsVenue() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner);
        VenueImage first = storedImage(profile, (short) 1);
        VenueImage second = storedImage(profile, (short) 2);
        VenueImage third = storedImage(profile, (short) 3);
        User other = venueUser();

        mockMvc.perform(put("/api/venues/{venueId}/images/order", profile.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[" + second.getId() + "," + first.getId() + ","
                                + third.getId() + "]}"))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.findAll()).hasSize(3);
    }

    // ----------------------------------------------------------- provider

    @Test
    void venueSummaryProvider_isKeyedByVenuePageIdAndChecksOwnership() throws Exception {
        User owner = venueUser();
        VenueProfile profile = profile(owner, "Summarised Venue");
        VenueImage image = venueImageRepository.save(VenueImage.create(
                profile, "venues/" + profile.getId() + "/" + UUID.randomUUID(), (short) 1,
                1000, 500, Instant.now()));
        User other = venueUser();

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(profile.getId()));

        assertThat(summaries).containsEntry(profile.getId(), new VenueSummary(
                "Summarised Venue",
                "/media/" + image.getObjectKey() + "-480.jpg"));
        assertThat(venueService.isOwnedBy(profile.getId(), owner.getId())).isTrue();
        assertThat(venueService.isOwnedBy(profile.getId(), other.getId())).isFalse();
        assertThat(venueService.isOwnedBy(999999L, owner.getId())).isFalse();
    }
}
