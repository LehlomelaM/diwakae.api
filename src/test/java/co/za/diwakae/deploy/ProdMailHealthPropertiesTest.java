package co.za.diwakae.deploy;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deployment-wiring guard that runs without a Spring context and without a container runtime: it
 * loads {@code application-prod.properties} from the test classpath and asserts the mail health
 * indicator is switched off.
 *
 * <p>This is the cheap twin of the bean assertion in {@link ProductionProfileIntegrationTest}. That
 * test needs Docker/Podman for its PostgreSQL container and is skipped when neither is available, so
 * on a plain dev workstation it proves nothing; this one still fails if a future edit re-enables the
 * mail probe. It matters because the mail indicator opens a real SMTP connection on every
 * {@code /actuator/health} call: a relay outage would turn the site's public liveness probe DOWN
 * (HTTP 503) even though the app serves requests without mail and send failures are already logged.
 */
class ProdMailHealthPropertiesTest {

    @Test
    void mailHealthIndicator_isDisabledInProd() throws IOException {
        InputStream resource = getClass().getClassLoader()
                .getResourceAsStream("application-prod.properties");
        assertThat(resource)
                .as("application-prod.properties must be on the test classpath")
                .isNotNull();

        Properties properties = new Properties();
        try (InputStream profile = resource) {
            properties.load(profile);
        }

        assertThat(properties.getProperty("management.health.mail.enabled"))
                .as("a mail relay outage must not make the public liveness probe report DOWN")
                .isEqualTo("false");
    }
}
