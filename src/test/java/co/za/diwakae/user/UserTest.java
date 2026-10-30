package co.za.diwakae.user;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    private static final Instant NOW = Instant.parse("2026-10-30T09:00:00Z");

    private User freshUser() {
        return User.builder()
                .email("entity-venue@example.com")
                .name("Cape Town Jazz Club")
                .passwordHash("$2a$10$hashedpassword")
                .role(Role.VENUE)
                .createdAt(NOW)
                .build();
    }

    @Test
    void isVerified_isFalseUntilMarkVerifiedIsCalled() {
        User user = freshUser();

        assertThat(user.getVerifiedAt()).isNull();
        assertThat(user.isVerified()).isFalse();
    }

    @Test
    void markVerified_recordsTheVerificationTimestamp() {
        User user = freshUser();

        user.markVerified(NOW);

        assertThat(user.getVerifiedAt()).isEqualTo(NOW);
        assertThat(user.isVerified()).isTrue();
    }

    @Test
    void markVerified_rejectsNull() {
        User user = freshUser();

        assertThatThrownBy(() -> user.markVerified(null))
                .isInstanceOf(NullPointerException.class);
        assertThat(user.isVerified()).isFalse();
    }
}
