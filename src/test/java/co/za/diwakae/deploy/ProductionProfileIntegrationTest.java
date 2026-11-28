package co.za.diwakae.deploy;

import com.jayway.jsonpath.JsonPath;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.mail.health.MailHealthIndicator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Prod-parity integration test: boots the real {@code prod} profile against a throwaway
 * {@code postgres:18} container and proves the deployment wiring end to end — Flyway applies
 * V1..V10 before Hibernate {@code validate} runs, the migrated schema (including the event-image,
 * venue-profile, email-verification and contact-message tables) serves the seeded reference data,
 * actuator stays public, the H2 console is off, CORS honours the configured origin, and
 * role-protected event creation persists.
 *
 * <p>This is the test that would have caught the Boot 4 packaging bug where raw
 * {@code flyway-core} left Flyway auto-configuration inactive and prod failed on an empty schema.
 * It is skipped automatically when Docker is unavailable and runs on the Docker-enabled CI runner
 * ({@code .github/workflows/ci.yml}).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("prod")
class ProductionProfileIntegrationTest {

    private static final String FRONTEND_ORIGIN = "https://app.example.com";
    private static final String USER_EMAIL = "prod-user@example.com";
    private static final String VENUE_EMAIL = "prod-venue@example.com";
    private static final String PASSWORD = "Secret123!";
    private static final String EVENT_TITLE = "Prod Parity Live";

    /** Test-only signing key (48 random bytes); passes the prod fail-fast without a real secret. */
    private static final String JWT_SECRET = randomSecret();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private Flyway flyway;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    @DynamicPropertySource
    static void prodProperties(DynamicPropertyRegistry registry) {
        // @ServiceConnection supplies the datasource at higher precedence, so the
        // ${SPRING_DATASOURCE_*} placeholders in application-prod.properties are never resolved.
        registry.add("app.jwt.secret", () -> JWT_SECRET);
        registry.add("app.cors.allowed-origins", () -> FRONTEND_ORIGIN);
        // Prod deliberately has no defaults for the SMTP credentials so a misconfigured deploy
        // fails fast. Dummy values keep the context loadable; nothing contacts the relay because
        // spring.mail.test-connection is false and this test never sends mail.
        registry.add("spring.mail.username", () -> "test-relay@example.com");
        registry.add("spring.mail.password", () -> "test-app-specific-password");
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void flyway_hasAppliedAllTenMigrations() {
        assertThat(flyway)
                .as("Flyway auto-configuration must be active under the prod profile")
                .isNotNull();

        Integer applied = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history", Integer.class);
        assertThat(applied).isEqualTo(10);
    }

    @Test
    void venueProfileSchema_matchesTheMigration() {
        // V9 drops the one-profile-per-account rule; the account FK must survive with its cascade.
        assertThat(jdbcTemplate.queryForList("""
                SELECT conname FROM pg_constraint WHERE conrelid = 'venue_profiles'::regclass
                """, String.class))
                .doesNotContain("venue_profiles_user_id_key");

        assertThat(jdbcTemplate.queryForList("""
                SELECT conname FROM pg_constraint WHERE conrelid = 'venue_images'::regclass
                """, String.class))
                .contains("uk_venue_images_venue_position", "ck_venue_images_position");

        String profileDeleteAction = jdbcTemplate.queryForObject("""
                SELECT confdeltype::text FROM pg_constraint
                WHERE conrelid = 'venue_profiles'::regclass AND contype = 'f'
                """, String.class);
        assertThat(profileDeleteAction).as("venue_profiles.user_id FK must cascade deletes")
                .isEqualTo("c");

        String imageDeleteAction = jdbcTemplate.queryForObject("""
                SELECT confdeltype::text FROM pg_constraint
                WHERE conrelid = 'venue_images'::regclass AND contype = 'f'
                """, String.class);
        assertThat(imageDeleteAction).as("venue_images.venue_id FK must cascade deletes")
                .isEqualTo("c");
    }

    @Test
    void eventsSchema_requiresTheVenueProfileAndDropsTheAccountLink() {
        Integer requiredVenueProfileColumns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'events'
                  AND column_name = 'venue_profile_id' AND is_nullable = 'NO'
                """, Integer.class);
        assertThat(requiredVenueProfileColumns)
                .as("V10 makes events.venue_profile_id NOT NULL")
                .isEqualTo(1);

        Integer accountVenueColumns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'events'
                  AND column_name = 'venue_id'
                """, Integer.class);
        assertThat(accountVenueColumns)
                .as("V10 drops the old events.venue_id account link")
                .isZero();

        Integer index = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                WHERE schemaname = 'public' AND tablename = 'events'
                  AND indexname = 'idx_events_venue_profile_id'
                """, Integer.class);
        assertThat(index).isEqualTo(1);
    }

    @Test
    void emailVerificationSchema_matchesTheMigration() {
        Integer verifiedAtColumns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'users'
                  AND column_name = 'verified_at' AND is_nullable = 'YES'
                """, Integer.class);
        assertThat(verifiedAtColumns).as("users.verified_at must exist and stay nullable")
                .isEqualTo(1);

        Integer tokenColumns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'email_verification_tokens'
                """, Integer.class);
        assertThat(tokenColumns).isEqualTo(6);

        Integer tokenIndex = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                WHERE schemaname = 'public' AND tablename = 'email_verification_tokens'
                  AND indexname = 'idx_email_verification_tokens_user_id'
                """, Integer.class);
        assertThat(tokenIndex).isEqualTo(1);
    }

    @Test
    void contactMessagesSchema_matchesTheMigration() {
        Integer columns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'contact_messages'
                """, Integer.class);
        assertThat(columns).isEqualTo(8);

        assertThat(jdbcTemplate.queryForList("""
                SELECT conname FROM pg_constraint WHERE conrelid = 'contact_messages'::regclass
                """, String.class))
                .contains("ck_contact_messages_category", "ck_contact_messages_status");

        String deleteAction = jdbcTemplate.queryForObject("""
                SELECT confdeltype::text FROM pg_constraint
                WHERE conrelid = 'contact_messages'::regclass AND contype = 'f'
                """, String.class);
        assertThat(deleteAction).as("user_id FK must null out, never delete the message")
                .isEqualTo("n");

        assertThat(jdbcTemplate.queryForList("""
                SELECT indexname FROM pg_indexes
                WHERE schemaname = 'public' AND tablename = 'contact_messages'
                """, String.class))
                .contains("idx_contact_messages_created_at", "idx_contact_messages_status",
                        "idx_contact_messages_user_id");
    }

    @Test
    void eventDateIndex_existsForTheOrderedFeed() {
        Integer index = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                WHERE schemaname = 'public' AND tablename = 'events'
                  AND indexname = 'idx_events_event_date'
                """, Integer.class);
        assertThat(index).isEqualTo(1);
    }

    @Test
    void eventImagesSchema_matchesTheMigration() {
        Integer columns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'event_images'
                """, Integer.class);
        assertThat(columns).isEqualTo(7);

        assertThat(jdbcTemplate.queryForList("""
                SELECT conname FROM pg_constraint WHERE conrelid = 'event_images'::regclass
                """, String.class))
                .contains("uk_event_images_event_position", "ck_event_images_position");

        Integer index = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_indexes
                WHERE schemaname = 'public' AND tablename = 'event_images'
                  AND indexname = 'idx_event_images_event_id'
                """, Integer.class);
        assertThat(index).isEqualTo(1);

        String deleteAction = jdbcTemplate.queryForObject("""
                SELECT confdeltype::text FROM pg_constraint
                WHERE conrelid = 'event_images'::regclass AND contype = 'f'
                """, String.class);
        assertThat(deleteAction).as("event_id FK must cascade deletes").isEqualTo("c");
    }

    @Test
    void referenceData_isServedFromTheMigratedSchema() throws Exception {
        mockMvc.perform(get("/api/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        mockMvc.perform(get("/api/genres"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7));
    }

    @Test
    void actuatorHealth_isPublicAndReportsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void mailHealthIndicator_isNotRegisteredInProd() {
        assertThat(context.getBeanNamesForType(MailHealthIndicator.class))
                .as("mail must not gate the public liveness probe: the mail indicator opens an SMTP "
                        + "connection on every /actuator/health call, and a relay outage must not "
                        + "report the site DOWN (management.health.mail.enabled=false in "
                        + "application-prod.properties)")
                .isEmpty();
    }

    @Test
    void h2Console_isNotReachableInProd() throws Exception {
        // 401, not 404: prod has no console rule at all, so /h2-console/ is not excluded from any
        // chain and falls through to anyRequest().authenticated() like every other unmapped path.
        // That is what keeps the console closed even if it were enabled by mistake.
        mockMvc.perform(get("/h2-console/"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cors_allowsOnlyTheConfiguredFrontendOrigin() throws Exception {
        mockMvc.perform(get("/api/cities").header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN));

        mockMvc.perform(get("/api/cities").header(HttpHeaders.ORIGIN, "https://evil.example.com"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void eventCreation_enforcesRolesAndPersistsForVenue() throws Exception {
        String userToken = verifiedToken(USER_EMAIL, "USER", null);
        String venueToken = verifiedToken(VENUE_EMAIL, "VENUE", "Prod Venue");
        Long venueProfileId = createVenueProfile(VENUE_EMAIL, "Prod Venue");

        Long cityId = firstId(getBody("/api/cities"));
        Long genreId = firstId(getBody("/api/genres"));

        // 19:00 SAST a month out keeps the payload deterministic and comfortably in the future.
        OffsetDateTime eventDate = OffsetDateTime.now(ZoneOffset.ofHours(2)).plusDays(30)
                .withHour(19).withMinute(0).withSecond(0).withNano(0);
        String eventJson = """
                {"title":"%s","description":"Created against the prod profile on PostgreSQL.",
                 "cityId":%d,"venueId":%d,"eventDate":"%s","genreIds":[%d]}"""
                .formatted(EVENT_TITLE, cityId, venueProfileId,
                        eventDate.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), genreId);

        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventJson))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventJson))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + venueToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(EVENT_TITLE))
                .andExpect(jsonPath("$.cityId").value(cityId.intValue()))
                .andExpect(jsonPath("$.venueId").value(venueProfileId.intValue()));

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value(EVENT_TITLE))
                .andExpect(jsonPath("$.content[0].cityId").value(cityId.intValue()))
                .andExpect(jsonPath("$.content[0].venueId").value(venueProfileId.intValue()));
    }

    /**
     * Seeds a verified account with SQL and logs in for its JWT. Registration alone cannot do this:
     * since MVP2 it answers 201 with a message only, and the verification token is stored hashed
     * (the raw value exists only in the mailed link). Inserting the row directly exercises the
     * migrated {@code users} schema, including {@code verified_at}.
     */
    private String verifiedToken(String email, String role, String name) throws Exception {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update("""
                INSERT INTO users (email, name, password_hash, role, created_at, verified_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, email, name, passwordEncoder.encode(PASSWORD), role, now, now);

        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(response, "$.token");
    }

    /**
     * V5 only backfills profiles for accounts that existed when it ran, so an account seeded after
     * the migrations needs its venue page created explicitly before it can own events.
     */
    private Long createVenueProfile(String email, String venueName) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long venueProfileId = jdbcTemplate.queryForObject("""
                INSERT INTO venue_profiles (
                    user_id, venue_name, contact_person, phone, street_address, suburb,
                    postal_code, venue_type, description, created_at, updated_at)
                SELECT id, ?, ?, '', '', '', '', 'OTHER', NULL, ?, ?
                FROM users WHERE email = ?
                RETURNING id
                """, Long.class, venueName, venueName, now, now, email);
        assertThat(venueProfileId).as("venue profile seeded for %s", email).isNotNull();
        return venueProfileId;
    }

    private String getBody(String uri) throws Exception {
        return mockMvc.perform(get(uri))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static Long firstId(String json) {
        return ((Number) JsonPath.read(json, "$[0].id")).longValue();
    }

    private static String randomSecret() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}