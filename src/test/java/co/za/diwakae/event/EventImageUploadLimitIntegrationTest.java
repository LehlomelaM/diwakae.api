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
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Upload-size cases must be rejected by the real multipart parser before the controller runs, so
 * this context starts an embedded server with tiny limits and sends an actual HTTP multipart
 * request (MockMvc builds a pre-parsed mock request and would bypass the parser limits).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.servlet.multipart.max-file-size=1KB",
                "spring.servlet.multipart.max-request-size=2KB"
        })
@ActiveProfiles("dev")
class EventImageUploadLimitIntegrationTest {

    @TempDir
    static Path MEDIA_ROOT;

    @DynamicPropertySource
    static void mediaProperties(DynamicPropertyRegistry registry) {
        registry.add("app.media.root", () -> MEDIA_ROOT.toString());
        registry.add("app.media.public-base-url", () -> "/media");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CityRepository cityRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventImageRepository eventImageRepository;

    @Autowired
    private GenreRepository genreRepository;

    private String venueToken;
    private Long eventId;

    @BeforeEach
    void setUp() {
        eventImageRepository.deleteAll();
        eventRepository.deleteAll();
        cityRepository.deleteAll();
        userRepository.deleteAll();
        genreRepository.deleteAll();

        User venue = userRepository.save(User.builder()
                .email("venue@example.com")
                .name("The Venue")
                .passwordHash("not-used")
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());
        City city = cityRepository.save(City.builder().name("Cape Town").build());
        Genre genre = genreRepository.save(Genre.builder().name("Amapiano").build());
        Event event = Event.builder()
                .venueProfileId(500L)
                .city(city)
                .title("Image Event")
                .eventDate(OffsetDateTime.now(ZoneOffset.ofHours(2)).plusDays(1))
                .build();
        // Every event carries at least one genre: the feed maps mainGenre from position 1, and this
        // row is left behind in the shared dev database for whichever test class runs next.
        event.getGenres().add(EventGenre.builder()
                .event(event)
                .genre(genre)
                .position(1)
                .build());
        event = eventRepository.save(event);

        String token = jwtService.generateToken(User.builder()
                .id(venue.getId())
                .email(venue.getEmail())
                .role(Role.VENUE)
                .build());
        this.venueToken = "Bearer " + token;
        this.eventId = event.getId();
    }

    @Test
    void uploadImage_overTheConfiguredLimitReturns413() throws IOException, InterruptedException {
        int status = HttpClient.newHttpClient().send(
                multipartRequest(new byte[2 * 1024]), HttpResponse.BodyHandlers.discarding()).statusCode();

        assertThat(status).isEqualTo(413);
        assertThat(eventImageRepository.count()).isZero();
    }

    @Test
    void uploadImage_overThePerFileLimitButUnderTheRequestLimitReturns413() throws IOException, InterruptedException {
        // Scaled-down equivalent of the production 10MB max-file-size / 12MB max-request-size pair:
        // the 1.5KB file exceeds max-file-size while the whole multipart request stays under 2KB.
        int status = HttpClient.newHttpClient().send(
                multipartRequest(new byte[1536]), HttpResponse.BodyHandlers.discarding()).statusCode();

        assertThat(status).isEqualTo(413);
        assertThat(eventImageRepository.count()).isZero();
    }

    private HttpRequest multipartRequest(byte[] fileBytes) throws IOException {
        String boundary = "----diwakae-test-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"large.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(fileBytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        return HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/events/" + eventId + "/images"))
                .header("Authorization", venueToken)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
    }
}
