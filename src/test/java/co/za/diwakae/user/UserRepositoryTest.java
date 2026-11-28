package co.za.diwakae.user;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("dev")
@Transactional
class UserRepositoryTest {

    private static final String HASH = "$2a$10$hashedpassword";

    @Autowired
    private UserRepository userRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private User venueAccount(String email) {
        return User.createAccount(email, "Cape Town Jazz Club", HASH, Role.VENUE, Instant.now());
    }

    @Test
    void save_persistsAccountCreatedThroughTheFactory() {
        User saved = userRepository.saveAndFlush(venueAccount("repo-venue@example.com"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getEmail()).isEqualTo("repo-venue@example.com");
        assertThat(saved.getName()).isEqualTo("Cape Town Jazz Club");
        assertThat(saved.getPasswordHash()).isEqualTo(HASH);
        assertThat(saved.getRole()).isEqualTo(Role.VENUE);
        assertThat(saved.getCreatedAt()).isNotNull();
    }

    @Test
    void save_allowsAUserAccountWithoutADisplayName() {
        User saved = userRepository.saveAndFlush(
                User.createAccount("repo-user@example.com", null, HASH, Role.USER, Instant.now()));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getName()).isNull();
        assertThat(saved.getRole()).isEqualTo(Role.USER);
    }

    @Test
    void save_persistsFreshUserAsUnverified() {
        User saved = userRepository.saveAndFlush(venueAccount("repo-unverified@example.com"));

        assertThat(saved.getVerifiedAt()).isNull();
        assertThat(saved.isVerified()).isFalse();
    }

    @Test
    void save_persistsVerifiedAtAndReadsItBack() {
        Instant verifiedAt = Instant.parse("2026-10-30T08:15:30Z");
        User pending = venueAccount("repo-verified@example.com");
        pending.markVerified(verifiedAt);

        userRepository.saveAndFlush(pending);
        entityManager.clear();

        User reloaded = userRepository.findByEmail("repo-verified@example.com").orElseThrow();
        assertThat(reloaded.getVerifiedAt()).isEqualTo(verifiedAt);
        assertThat(reloaded.isVerified()).isTrue();
    }

    @Test
    void findByEmail_returnsMatchingUser() {
        userRepository.saveAndFlush(venueAccount("repo-find@example.com"));

        assertThat(userRepository.findByEmail("repo-find@example.com"))
                .isPresent()
                .get()
                .extracting(User::getName)
                .isEqualTo("Cape Town Jazz Club");
    }

    @Test
    void findByEmail_returnsEmptyForUnknownEmail() {
        assertThat(userRepository.findByEmail("repo-missing@example.com")).isEmpty();
    }

    @Test
    void existsByEmail_isTrueForExistingEmail() {
        userRepository.saveAndFlush(venueAccount("repo-exists@example.com"));

        assertThat(userRepository.existsByEmail("repo-exists@example.com")).isTrue();
    }

    @Test
    void existsByEmail_isFalseForUnknownEmail() {
        assertThat(userRepository.existsByEmail("repo-missing@example.com")).isFalse();
    }

    @Test
    void save_rejectsDuplicateEmail() {
        userRepository.saveAndFlush(venueAccount("repo-duplicate@example.com"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(venueAccount("repo-duplicate@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
