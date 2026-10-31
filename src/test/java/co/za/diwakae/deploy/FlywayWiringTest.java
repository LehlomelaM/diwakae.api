package co.za.diwakae.deploy;

import org.junit.jupiter.api.Test;
import org.springframework.util.ClassUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deployment-wiring guard that runs without a Spring context: prod only migrates its schema if the
 * Flyway auto-configuration class is on the runtime classpath and the versioned scripts are packaged.
 *
 * <p>Spring Boot 4 moved {@code FlywayAutoConfiguration} out of {@code spring-boot-autoconfigure}
 * into the {@code spring-boot-flyway} module, so a raw {@code org.flywaydb:flyway-core} dependency
 * is not enough: prod boots with {@code ddl-auto=validate} against an empty PostgreSQL database and
 * fails with "missing table [cities]" without it. This test fails in exactly that situation.
 */
class FlywayWiringTest {

    private static final String FLYWAY_AUTO_CONFIGURATION =
            "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration";

    private static final List<String> MIGRATIONS = List.of(
            "db/migration/V1__baseline.sql",
            "db/migration/V2__seed_reference_data.sql",
            "db/migration/V3__normalize_user_emails.sql",
            "db/migration/V4__event_images.sql",
            "db/migration/V5__venue_profiles.sql",
            "db/migration/V6__email_verification.sql",
            "db/migration/V7__events_event_date_index.sql",
            "db/migration/V8__contact_messages.sql",
            "db/migration/V9__venue_profile_multi.sql",
            "db/migration/V10__events_require_venue_profile.sql");

    @Test
    void flywayAutoConfiguration_isOnTheClasspath() {
        assertThat(ClassUtils.isPresent(FLYWAY_AUTO_CONFIGURATION, getClass().getClassLoader()))
                .as("%s must be on the classpath (provided by spring-boot-starter-flyway)",
                        FLYWAY_AUTO_CONFIGURATION)
                .isTrue();
    }

    @Test
    void versionedMigrations_areOnTheClasspath() {
        ClassLoader classLoader = getClass().getClassLoader();
        assertThat(MIGRATIONS).hasSize(10);
        assertThat(MIGRATIONS).allSatisfy(migration ->
                assertThat(classLoader.getResource(migration))
                        .as("classpath resource %s", migration)
                        .isNotNull());
    }
}