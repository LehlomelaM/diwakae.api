package co.za.diwakae.user;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    private static final Instant CREATED_AT = Instant.parse("2026-10-30T09:00:00Z");
    private static final Instant VERIFIED_AT = Instant.parse("2026-10-30T10:00:00Z");
    private static final String EMAIL = "entity-venue@example.com";
    private static final String NAME = "Cape Town Jazz Club";
    private static final String HASH = "$2a$10$hashedpassword";

    private User freshUser() {
        return User.createAccount(EMAIL, NAME, HASH, Role.VENUE, CREATED_AT);
    }

    @Test
    void createAccount_recordsTheAccountDetails() {
        User user = freshUser();

        assertThat(user.getEmail()).isEqualTo(EMAIL);
        assertThat(user.getName()).isEqualTo(NAME);
        assertThat(user.getPasswordHash()).isEqualTo(HASH);
        assertThat(user.getRole()).isEqualTo(Role.VENUE);
        assertThat(user.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void createAccount_startsUnverified() {
        User user = freshUser();

        assertThat(user.getVerifiedAt()).isNull();
        assertThat(user.isVerified()).isFalse();
    }

    @Test
    void createAccount_allowsAUserWithoutADisplayName() {
        User user = User.createAccount("entity-user@example.com", null, HASH, Role.USER, CREATED_AT);

        assertThat(user.getName()).isNull();
        assertThat(user.getRole()).isEqualTo(Role.USER);
    }

    @Test
    void createAccount_rejectsAVenueWithoutADisplayName() {
        assertThatThrownBy(() -> User.createAccount(EMAIL, "  ", HASH, Role.VENUE, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void createAccount_rejectsABlankEmail() {
        assertThatThrownBy(() -> User.createAccount(" ", NAME, HASH, Role.VENUE, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("email");
    }

    @Test
    void createAccount_rejectsANullEmail() {
        assertThatThrownBy(() -> User.createAccount(null, NAME, HASH, Role.VENUE, CREATED_AT))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void createAccount_rejectsABlankPasswordHash() {
        assertThatThrownBy(() -> User.createAccount(EMAIL, NAME, "", Role.VENUE, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("passwordHash");
    }

    @Test
    void createAccount_rejectsAMissingCreatedAt() {
        assertThatThrownBy(() -> User.createAccount(EMAIL, NAME, HASH, Role.VENUE, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void createAccount_rejectsAMissingRole() {
        assertThatThrownBy(() -> User.createAccount(EMAIL, NAME, HASH, null, CREATED_AT))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void markVerified_recordsTheVerificationTimestamp() {
        User user = freshUser();

        user.markVerified(VERIFIED_AT);

        assertThat(user.getVerifiedAt()).isEqualTo(VERIFIED_AT);
        assertThat(user.isVerified()).isTrue();
    }

    @Test
    void markVerified_keepsTheFirstTimestamp() {
        User user = freshUser();
        user.markVerified(VERIFIED_AT);

        user.markVerified(VERIFIED_AT.plusSeconds(60));

        assertThat(user.getVerifiedAt()).isEqualTo(VERIFIED_AT);
    }

    @Test
    void markVerified_rejectsNull() {
        User user = freshUser();

        assertThatThrownBy(() -> user.markVerified(null))
                .isInstanceOf(NullPointerException.class);
        assertThat(user.isVerified()).isFalse();
    }

    @Test
    void builder_rehydratesAnAlreadyVerifiedAccount() {
        User user = User.builder()
                .id(7L)
                .email(EMAIL)
                .name(NAME)
                .passwordHash(HASH)
                .role(Role.VENUE)
                .createdAt(CREATED_AT)
                .verifiedAt(VERIFIED_AT)
                .build();

        assertThat(user.getId()).isEqualTo(7L);
        assertThat(user.isVerified()).isTrue();
        assertThat(user.getVerifiedAt()).isEqualTo(VERIFIED_AT);
    }
}
