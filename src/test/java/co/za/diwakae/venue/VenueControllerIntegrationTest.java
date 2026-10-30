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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ExtendWith(RestDocumentationExtension.class)
class VenueControllerIntegrationTest {

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; validation errors join each field as `field: message`")
    };

    /** The image fields are optional so the same descriptor works for a profile with no images yet. */
    private static final FieldDescriptor[] VENUE_PROFILE_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("id").description("Auto-increment venue-profile identifier"),
            fieldWithPath("venueName").description("Public venue name"),
            fieldWithPath("contactPerson").description("Contact person for the venue"),
            fieldWithPath("phone").description("Contact phone number; empty when the profile was backfilled"),
            fieldWithPath("streetAddress").description("Street address; empty when the profile was backfilled"),
            fieldWithPath("suburb").description("Suburb; empty when the profile was backfilled"),
            fieldWithPath("postalCode").description("Postal code; empty when the profile was backfilled"),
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

    /** Every field is optional because this is a partial update: an absent field is left unchanged. */
    private static final FieldDescriptor[] VENUE_PROFILE_REQUEST = new FieldDescriptor[] {
            fieldWithPath("venueName").description("Venue name, at most 255 characters; must not be blank when present").optional().type(JsonFieldType.STRING),
            fieldWithPath("contactPerson").description("Contact person, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("phone").description("Contact phone number, at most 64 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("streetAddress").description("Street address, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("suburb").description("Suburb, at most 255 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("postalCode").description("Postal code, at most 16 characters").optional().type(JsonFieldType.STRING),
            fieldWithPath("venueType").description("Venue type; a `VenueType` value such as `LIVE_MUSIC_VENUE` or `OTHER`").optional().type(JsonFieldType.STRING),
            fieldWithPath("description").description("Free-text venue description").optional().type(JsonFieldType.STRING)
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

    private VenueProfile profile(User owner) {
        Instant now = Instant.now();
        return venueProfileRepository.save(new VenueProfile(
                owner.getId(),
                "The Venue",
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

    private VenueProfile backfilledProfile(User owner) {
        Instant now = Instant.now();
        return venueProfileRepository.save(new VenueProfile(
                owner.getId(),
                "Backfilled Venue",
                "Backfilled Venue",
                "",
                "",
                "",
                "",
                VenueType.OTHER,
                null,
                now,
                now));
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

    // ------------------------------------------------------------- profile read

    @Test
    void getProfile_returnsTheAuthenticatedVenuesProfile() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(get("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueName").value("The Venue"))
                .andExpect(jsonPath("$.contactPerson").value("Nomsa"))
                .andExpect(jsonPath("$.phone").value("0115550100"))
                .andExpect(jsonPath("$.streetAddress").value("1 Main Road"))
                .andExpect(jsonPath("$.suburb").value("Braamfontein"))
                .andExpect(jsonPath("$.postalCode").value("2001"))
                .andExpect(jsonPath("$.venueType").value("LIVE_MUSIC_VENUE"))
                .andExpect(jsonPath("$.description").value("Live music on weekends."))
                .andExpect(jsonPath("$.images").isEmpty())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andDo(document("venue-profile-get",
                        responseFields(VENUE_PROFILE_RESPONSE)));
    }

    @Test
    void getProfile_returns404WhenTheAccountHasNoProfile() throws Exception {
        User venue = venueUser();

        mockMvc.perform(get("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Venue profile not found"))
                .andDo(document("venue-profile-not-found",
                        responseFields(ERROR_RESPONSE)));
    }

    @Test
    void getProfile_returns401WithoutAToken() throws Exception {
        mockMvc.perform(get("/api/venues/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getProfile_returns403ForANonVenueAccount() throws Exception {
        User user = nonVenueUser();

        mockMvc.perform(get("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(user)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getProfile_readsABackfilledProfileWithEmptyStringsAndOtherType() throws Exception {
        User venue = venueUser();
        backfilledProfile(venue);

        mockMvc.perform(get("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueName").value("Backfilled Venue"))
                .andExpect(jsonPath("$.phone").value(""))
                .andExpect(jsonPath("$.streetAddress").value(""))
                .andExpect(jsonPath("$.suburb").value(""))
                .andExpect(jsonPath("$.postalCode").value(""))
                .andExpect(jsonPath("$.venueType").value("OTHER"));
    }

    // ----------------------------------------------------------- profile update

    @Test
    void patchProfile_updatesOnlyTheProvidedFields() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(patch("/api/venues/me")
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
                        requestFields(VENUE_PROFILE_REQUEST),
                        responseFields(VENUE_PROFILE_RESPONSE)));
    }

    @Test
    void patchProfile_ignoresANonOwnerIdInTheBody() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        User other = venueUser();

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"Still Mine\",\"userId\":" + other.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(profile.getId().intValue()))
                .andExpect(jsonPath("$.venueName").value("Still Mine"));

        assertThat(venueProfileRepository.findByUserId(venue.getId()))
                .isPresent()
                .get()
                .extracting(VenueProfile::getUserId)
                .isEqualTo(venue.getId());
    }

    @Test
    void patchProfile_acceptsVenueTypeOther() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueType\":\"OTHER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueType").value("OTHER"));
    }

    @Test
    void patchProfile_rejectsTheRemovedConferenceCentreType() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueType\":\"CONFERENCE_CENTRE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void patchProfile_updatesABackfilledEmptyStringProfile() throws Exception {
        User venue = venueUser();
        backfilledProfile(venue);

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0215550100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueName").value("Backfilled Venue"))
                .andExpect(jsonPath("$.phone").value("0215550100"))
                .andExpect(jsonPath("$.streetAddress").value(""))
                .andExpect(jsonPath("$.venueType").value("OTHER"));
    }

    @Test
    void patchProfile_rejectsABlankRequiredField() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("venueName")));
    }

    @Test
    void patchProfile_rejectsAFieldLongerThanItsColumn() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"" + "x".repeat(256) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("venueName")));
    }

    @Test
    void patchProfile_rejectsAnUnknownVenueType() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueType\":\"NOT_A_TYPE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void patchProfile_returns404WhenTheAccountHasNoProfile() throws Exception {
        User venue = venueUser();

        mockMvc.perform(patch("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"No Profile\"}"))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------- images

    @Test
    void uploadImage_storesJpegVariantsUnderTheVenuePrefix() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);

        mockMvc.perform(multipart("/api/venues/me/images")
                        .file(imagePart(jpegImage(2000, 1000)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isOk())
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
        profile(venue);
        byte[] jpeg = jpegImage(600, 400);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/api/venues/me/images")
                            .file(imagePart(jpeg))
                            .header(HttpHeaders.AUTHORIZATION, token(venue)))
                    .andExpect(status().isOk());
        }
        long filesBeforeFourth = storedVariantCount();

        mockMvc.perform(multipart("/api/venues/me/images")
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
    void uploadImage_returns404WhenTheAccountHasNoProfile() throws Exception {
        User venue = venueUser();

        mockMvc.perform(multipart("/api/venues/me/images")
                        .file(imagePart(jpegImage(600, 400)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.count()).isZero();
    }

    @Test
    void deleteImage_removesTheRowAndEveryVariantFile() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(multipart("/api/venues/me/images")
                        .file(imagePart(jpegImage(1000, 500)))
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isOk());
        VenueImage image = venueImageRepository.findAll().getFirst();
        List<Path> files = List.of(
                MEDIA_ROOT.resolve(image.getObjectKey() + "-480.jpg"),
                MEDIA_ROOT.resolve(image.getObjectKey() + "-960.jpg"));
        assertThat(files).allMatch(Files::exists);

        mockMvc.perform(delete("/api/venues/me/images/{imageId}", image.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNoContent())
                .andDo(document("venue-image-delete",
                        pathParameters(parameterWithName("imageId")
                                .description("Identifier of the venue image to delete"))));

        assertThat(venueImageRepository.count()).isZero();
        assertThat(files).noneMatch(Files::exists);
    }

    @Test
    void deleteImage_returns404ForAnotherVenuesImageAndLeavesItUntouched() throws Exception {
        User owner = venueUser();
        profile(owner);
        mockMvc.perform(multipart("/api/venues/me/images")
                        .file(imagePart(jpegImage(1000, 500)))
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk());
        VenueImage image = venueImageRepository.findAll().getFirst();

        User other = venueUser();
        profile(other);

        mockMvc.perform(delete("/api/venues/me/images/{imageId}", image.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isNotFound());

        assertThat(venueImageRepository.count()).isEqualTo(1);
        assertThat(MEDIA_ROOT.resolve(image.getObjectKey() + "-480.jpg")).exists();
    }

    @Test
    void deleteImage_returns404ForAnUnknownImage() throws Exception {
        User venue = venueUser();
        profile(venue);

        mockMvc.perform(delete("/api/venues/me/images/{imageId}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isNotFound());
    }

    @Test
    void profileResponse_includesImagesOrderedByPosition() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        Instant now = Instant.now();
        venueImageRepository.save(VenueImage.create(
                profile, "venues/" + profile.getId() + "/" + UUID.randomUUID(), (short) 1,
                1000, 500, now));
        venueImageRepository.save(VenueImage.create(
                profile, "venues/" + profile.getId() + "/" + UUID.randomUUID(), (short) 2,
                800, 400, now));

        mockMvc.perform(get("/api/venues/me")
                        .header(HttpHeaders.AUTHORIZATION, token(venue)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].position").value(1))
                .andExpect(jsonPath("$.images[1].position").value(2))
                .andExpect(header().exists("Content-Type"));
    }

    @Test
    void venueSummaryProvider_returnsTheProfileNameAndCardImageForTheEventFeed() throws Exception {
        User venue = venueUser();
        VenueProfile profile = profile(venue);
        VenueImage image = venueImageRepository.save(VenueImage.create(
                profile, "venues/" + profile.getId() + "/" + UUID.randomUUID(), (short) 1,
                1000, 500, Instant.now()));

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(venue.getId()));

        assertThat(summaries).containsEntry(venue.getId(), new VenueSummary(
                "The Venue",
                "/media/" + image.getObjectKey() + "-480.jpg"));
    }
}
