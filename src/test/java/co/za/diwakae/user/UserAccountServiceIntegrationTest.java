package co.za.diwakae.user;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the real transaction boundary of {@link UserAccountService#register} against the
 * H2-backed dev context. Deliberately not {@code @Transactional}: the service's own transactions
 * must commit and roll back for the duplicate-signup path to be proved.
 */
@SpringBootTest
@ActiveProfiles("dev")
class UserAccountServiceIntegrationTest {

    private static final String EMAIL = "service-integration-duplicate@example.com";
    private static final String NAME = "Cape Town Jazz Club";
    private static final String HASH = "$2a$10$hashedpassword";
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private UserRepository userRepository;

    @AfterEach
    void removeFixtureAccount() {
        userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);
    }

    @Test
    void register_returnsEmptyForAnExistingAddressWithoutAFailedTransaction() {
        User existing = userRepository.saveAndFlush(
                User.createAccount(EMAIL, NAME, HASH, Role.VENUE, CREATED_AT));

        // A duplicate signup must resolve to empty, not throw a conflict, a rollback exception or
        // any other transaction error.
        Optional<User> registered = userAccountService.register(EMAIL, "Other Venue", "other-hash", Role.VENUE);

        assertThat(registered).isEmpty();
        assertThat(userRepository.findAll())
                .filteredOn(account -> EMAIL.equals(account.getEmail()))
                .hasSize(1);

        User stored = userRepository.findByEmail(EMAIL).orElseThrow();
        assertThat(stored.getId()).isEqualTo(existing.getId());
        assertThat(stored.getName()).isEqualTo(NAME);
        assertThat(stored.getPasswordHash()).isEqualTo(HASH);
        assertThat(stored.getRole()).isEqualTo(Role.VENUE);
        assertThat(stored.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(stored.isVerified()).isFalse();
    }
}
