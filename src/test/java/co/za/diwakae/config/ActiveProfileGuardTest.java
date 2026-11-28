package co.za.diwakae.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActiveProfileGuardTest {

    private static final String MESSAGE = "No Spring profile is active. Set SPRING_PROFILES_ACTIVE to 'dev' or 'prod' before starting: dev uses in-memory H2 and the committed placeholder JWT secret, prod uses PostgreSQL and environment-provided secrets. The application refuses to start with the implicit defaults.";

    @Test
    void postProcessor_throwsWhenNoProfileIsActive() {
        MockEnvironment environment = new MockEnvironment();
        BeanFactoryPostProcessor guard = ActiveProfileGuard.activeProfileCheckPostProcessor(environment);

        assertThatThrownBy(() -> guard.postProcessBeanFactory(new DefaultListableBeanFactory()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MESSAGE);
    }

    @Test
    void postProcessor_acceptsDevProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        BeanFactoryPostProcessor guard = ActiveProfileGuard.activeProfileCheckPostProcessor(environment);

        assertThatCode(() -> guard.postProcessBeanFactory(new DefaultListableBeanFactory()))
                .doesNotThrowAnyException();
    }

    @Test
    void postProcessor_acceptsProdProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        BeanFactoryPostProcessor guard = ActiveProfileGuard.activeProfileCheckPostProcessor(environment);

        assertThatCode(() -> guard.postProcessBeanFactory(new DefaultListableBeanFactory()))
                .doesNotThrowAnyException();
    }

    @Test
    void postProcessor_rejectsNullEnvironment() {
        assertThatThrownBy(() -> ActiveProfileGuard.activeProfileCheckPostProcessor(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("environment must not be null");
    }
}
