package co.za.diwakae.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Objects;

/**
 * Fails the application context when no Spring profile is active.
 *
 * <p>This class has one reason to exist: a forgotten {@code SPRING_PROFILES_ACTIVE} must not
 * silently boot the dev stack. Without a profile, the framework falls back to the committed
 * defaults, which means the H2 console is reachable, the placeholder JWT secret signs real tokens,
 * and the schema is created and dropped per boot ({@code create-drop}). Refusing to start turns
 * that silent, insecure deployment into a loud configuration error instead.
 *
 * <p><strong>Why this is a {@link BeanFactoryPostProcessor} and not an ordinary bean.</strong>
 * Do not "simplify" it back into a configuration bean that validates in its constructor. Singletons
 * are instantiated in definition order, and {@code flywayInitializer} is an ordinary singleton that
 * migrates the database before this class would be reached. An unprofiled boot would then die with
 * a {@code FlywayMigrateException} (or a datasource auto-configuration error) and the operator
 * would never see the message below. Bean-factory post-processors are instantiated and invoked
 * before any ordinary singleton exists, so the check fires first.
 *
 * <p>That ordering also requires the {@code @Bean} method to be {@code static}: a static method of
 * a configuration class is processed during configuration-class parsing, early enough for Spring to
 * register the returned post-processor instead of instantiating it as a regular bean. A non-static
 * {@code @Bean} method would force the configuration class itself to be instantiated too late.
 */
@Configuration(proxyBeanMethods = false)
public class ActiveProfileGuard {

    private static final String MESSAGE = "No Spring profile is active. Set SPRING_PROFILES_ACTIVE to 'dev' or 'prod' before starting: dev uses in-memory H2 and the committed placeholder JWT secret, prod uses PostgreSQL and environment-provided secrets. The application refuses to start with the implicit defaults.";

    /**
     * Static on purpose: Spring registers the returned post-processor during configuration-class
     * parsing, so the check runs before {@code flywayInitializer} and every other singleton.
     *
     * <p>The bean name deliberately differs from the configuration class name; a name such as
     * {@code activeProfileGuard} would collide with this class's own bean definition.
     */
    @Bean
    static BeanFactoryPostProcessor activeProfileCheckPostProcessor(Environment environment) {
        Environment requiredEnvironment = Objects.requireNonNull(
                environment, "environment must not be null");
        return beanFactory -> requireActiveProfile(requiredEnvironment);
    }

    /**
     * Package-private so the unit test exercises the exact check the registered post-processor
     * runs, without booting a context.
     */
    static void requireActiveProfile(Environment environment) {
        if (environment.getActiveProfiles().length == 0) {
            throw new IllegalStateException(MESSAGE);
        }
    }
}
