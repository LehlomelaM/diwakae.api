package co.za.diwakae.auth;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.exception.EmailNotVerifiedException;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserAccountService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CredentialsVerifierTest {

    private static final String EMAIL = "venue@example.com";
    private static final String PASSWORD = "secret123";

    @Mock
    private UserAccountService accountService;

    private CredentialsVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new CredentialsVerifier(accountService);
    }

    private User user() {
        return User.builder()
                .id(10L)
                .email(EMAIL)
                .role(Role.VENUE)
                .build();
    }

    private User verifiedUser() {
        User user = user();
        user.markVerified(Instant.now());
        return user;
    }

    @Test
    void verify_returnsTheVerifiedAccountForAValidPassword() {
        User user = verifiedUser();
        given(accountService.authenticate(EMAIL, PASSWORD)).willReturn(Optional.of(user));

        assertThat(verifier.verify(EMAIL, PASSWORD)).isSameAs(user);
        verify(accountService).authenticate(EMAIL, PASSWORD);
    }

    @Test
    void verify_throwsBadCredentialsWhenTheAccountSeamRejectsAnUnknownEmail() {
        given(accountService.authenticate(EMAIL, PASSWORD)).willReturn(Optional.empty());

        assertThatThrownBy(() -> verifier.verify(EMAIL, PASSWORD))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(ErrorMessages.INVALID_CREDENTIALS);
    }

    @Test
    void verify_throwsBadCredentialsForWrongPassword() {
        given(accountService.authenticate(EMAIL, PASSWORD)).willReturn(Optional.empty());

        assertThatThrownBy(() -> verifier.verify(EMAIL, PASSWORD))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(ErrorMessages.INVALID_CREDENTIALS);
    }

    @Test
    void verify_throwsEmailNotVerifiedForCorrectPasswordOnAnUnverifiedAccount() {
        given(accountService.authenticate(EMAIL, PASSWORD)).willReturn(Optional.of(user()));

        assertThatThrownBy(() -> verifier.verify(EMAIL, PASSWORD))
                .isInstanceOf(EmailNotVerifiedException.class)
                .hasMessage(ErrorMessages.EMAIL_NOT_VERIFIED);
    }

    @Test
    void verify_keepsThe401MeaningWhenThePasswordIsWrongOnAnUnverifiedAccount() {
        given(accountService.authenticate(EMAIL, PASSWORD)).willReturn(Optional.empty());

        assertThatThrownBy(() -> verifier.verify(EMAIL, PASSWORD))
                .isInstanceOf(BadCredentialsException.class)
                .isNotInstanceOf(EmailNotVerifiedException.class);
    }
}
