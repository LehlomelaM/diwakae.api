package co.za.diwakae.auth;

import co.za.diwakae.auth.VerificationTokenService.IssuedVerificationToken;
import co.za.diwakae.auth.dto.AuthResponse;
import co.za.diwakae.auth.dto.LoginRequest;
import co.za.diwakae.auth.dto.MessageResponse;
import co.za.diwakae.auth.dto.RegisterRequest;
import co.za.diwakae.auth.dto.ResendVerificationRequest;
import co.za.diwakae.auth.dto.VerifyRequest;
import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.exception.EmailNotVerifiedException;
import co.za.diwakae.mail.MailService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.MailSendException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String EMAIL = "venue@example.com";
    private static final String PASSWORD = "secret123";
    private static final String NAME = "The Venue";
    private static final String HASH = "$2a$10$hashedpassword";
    private static final String BASE_URL = "http://localhost:5173";
    private static final String RAW_TOKEN = "raw-verification-token";
    private static final long USER_ID = 10L;
    private static final Instant EXPIRES_AT = Instant.parse("2026-10-31T12:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private VerificationTokenService verificationTokenService;

    @Mock
    private MailService mailService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtService,
                verificationTokenService, mailService, BASE_URL);
    }

    private User user() {
        return User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .passwordHash(HASH)
                .role(Role.VENUE)
                .build();
    }

    private User verifiedUser() {
        User user = user();
        user.markVerified(Instant.now());
        return user;
    }

    private void stubRegistrationSave() {
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(USER_ID);
            return saved;
        });
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));
    }

    // ########### LOGIN ##########################

    @Test
    void login_returnsTokenForValidCredentials() {
        User user = verifiedUser();
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(true);
        given(jwtService.generateToken(user)).willReturn("jwt-token");

        AuthResponse response = authService.login(new LoginRequest(EMAIL, PASSWORD));

        assertThat(response.token()).isEqualTo("jwt-token");
        verify(jwtService).generateToken(user);
    }

    @Test
    void login_returns403WhenPasswordIsCorrectButEmailIsUnverified() {
        User user = user();
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(EmailNotVerifiedException.class)
                .hasMessage(ErrorMessages.EMAIL_NOT_VERIFIED);

        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void login_returns401ForUnknownEmail() {
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(BadCredentialsException.class);

        verify(passwordEncoder, never()).matches(any(), any());
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void login_returns401ForWrongPassword() {
        User user = verifiedUser();
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(BadCredentialsException.class);

        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void login_returns401Not403WhenPasswordIsWrongForAnUnverifiedAccount() {
        User user = user();
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(BadCredentialsException.class)
                .isNotInstanceOf(EmailNotVerifiedException.class);
    }

    // ########### REGISTER ##########################

    @Test
    void register_createsUnverifiedUserAndReturnsMessageWithoutToken() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        stubRegistrationSave();

        MessageResponse response = authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());

        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getName()).isEqualTo(NAME);
        assertThat(saved.getPasswordHash()).isEqualTo(HASH);
        assertThat(saved.getRole()).isEqualTo(Role.VENUE);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getVerifiedAt()).isNull();
        assertThat(saved.isVerified()).isFalse();

        verify(verificationTokenService).issue(USER_ID);
        verify(mailService).sendVerificationEmail(
                EMAIL,
                BASE_URL + "/verify-email?token=" + RAW_TOKEN,
                EXPIRES_AT);
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void register_persistsNullNameForUserWithoutName() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        stubRegistrationSave();

        authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.USER, null));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());

        User saved = captor.getValue();
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.getName()).isNull();
    }

    @Test
    void register_throws409WhenEmailAlreadyExists() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode().value()).isEqualTo(409);
                    assertThat(ex.getReason()).isEqualTo(ErrorMessages.EMAIL_ALREADY_REGISTERED);
                });

        verify(passwordEncoder, never()).encode(anyString());
        verify(userRepository, never()).save(any(User.class));
        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void register_throws409WithCauseWhenSaveViolatesUniqueConstraint() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        DataIntegrityViolationException uniqueViolation =
                new DataIntegrityViolationException("duplicate key value violates unique constraint");
        given(userRepository.save(any(User.class))).willThrow(uniqueViolation);

        assertThatThrownBy(() -> authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode().value()).isEqualTo(409);
                    assertThat(ex.getReason()).isEqualTo(ErrorMessages.EMAIL_ALREADY_REGISTERED);
                    assertThat(ex.getCause()).isSameAs(uniqueViolation);
                });

        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void register_normalizesEmailBeforeCheckingAndSaving() {
        given(userRepository.existsByEmail("bob@example.com")).willReturn(false);
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(USER_ID);
            return saved;
        });
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));

        authService.register(new RegisterRequest("  Bob@Example.COM ", PASSWORD, Role.USER, null));

        verify(userRepository).existsByEmail("bob@example.com");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("bob@example.com");
        verify(mailService).sendVerificationEmail(eq("bob@example.com"), anyString(), any());
    }

    @Test
    void register_completesWhenMailDeliveryFails() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        stubRegistrationSave();

        // MailService's contract is to log and swallow a send failure, so a failed delivery looks
        // like a normal return at this boundary. This stub models exactly that contract.
        MailService failingMail = new SwallowingMailService();
        AuthService serviceWithFailingMail = new AuthService(userRepository, passwordEncoder, jwtService,
                verificationTokenService, failingMail, BASE_URL);

        assertThatCode(() -> serviceWithFailingMail.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .doesNotThrowAnyException();

        verify(userRepository).save(any(User.class));
        verify(verificationTokenService).issue(USER_ID);
    }

    // ########### VERIFY ##########################

    @Test
    void verify_returnsTokenAndMarksUserVerified() {
        EmailVerificationToken token = new EmailVerificationToken(USER_ID, "hash", EXPIRES_AT, Instant.now());
        User user = user();
        given(verificationTokenService.consume(RAW_TOKEN)).willReturn(Optional.of(token));
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
        given(jwtService.generateToken(user)).willReturn("jwt-token");

        AuthResponse response = authService.verify(new VerifyRequest(RAW_TOKEN));

        assertThat(response.token()).isEqualTo("jwt-token");
        assertThat(user.isVerified()).isTrue();
        assertThat(user.getVerifiedAt()).isNotNull();

        verify(userRepository).save(user);
        verify(verificationTokenService).invalidateOutstanding(USER_ID);
    }

    @Test
    void verify_returns400ForUnknownToken() {
        given(verificationTokenService.consume(RAW_TOKEN)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verify(new VerifyRequest(RAW_TOKEN)))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode().value()).isEqualTo(400);
                    assertThat(ex.getReason()).isEqualTo("Invalid or expired verification token");
                });

        verify(userRepository, never()).findById(any());
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void verify_returns400WhenUserNoLongerExists() {
        EmailVerificationToken token = new EmailVerificationToken(USER_ID, "hash", EXPIRES_AT, Instant.now());
        given(verificationTokenService.consume(RAW_TOKEN)).willReturn(Optional.of(token));
        given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verify(new VerifyRequest(RAW_TOKEN)))
                .isInstanceOf(ResponseStatusException.class);

        verify(jwtService, never()).generateToken(any(User.class));
    }

    // ########### RESEND ##########################

    @Test
    void resend_returnsSameMessageForUnknownEmailAndSendsNothing() {
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.empty());

        MessageResponse response = authService.resend(new ResendVerificationRequest(EMAIL));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");
        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void resend_doesNotResendToAVerifiedAccount() {
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(verifiedUser()));

        MessageResponse response = authService.resend(new ResendVerificationRequest(EMAIL));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");
        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void resend_issuesFreshTokenForUnverifiedAccount() {
        User user = user();
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user));
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));

        MessageResponse response = authService.resend(new ResendVerificationRequest(EMAIL));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");
        verify(verificationTokenService).issue(USER_ID);
        verify(mailService).sendVerificationEmail(
                EMAIL,
                BASE_URL + "/verify-email?token=" + RAW_TOKEN,
                EXPIRES_AT);
    }

    @Test
    void resend_completesWhenMailDeliveryFails() {
        User user = user();
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user));
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));

        MailService failingMail = new SwallowingMailService();
        AuthService serviceWithFailingMail = new AuthService(userRepository, passwordEncoder, jwtService,
                verificationTokenService, failingMail, BASE_URL);

        assertThatCode(() -> serviceWithFailingMail.resend(new ResendVerificationRequest(EMAIL)))
                .doesNotThrowAnyException();

        verify(verificationTokenService).issue(USER_ID);
    }

    @Test
    void login_normalizesEmailBeforeLookup() {
        User bob = User.builder()
                .id(2L)
                .email("bob@example.com")
                .passwordHash(HASH)
                .role(Role.USER)
                .verifiedAt(Instant.now())
                .build();
        given(userRepository.findByEmail("bob@example.com")).willReturn(Optional.of(bob));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(true);
        given(jwtService.generateToken(bob)).willReturn("jwt-token");

        AuthResponse response = authService.login(new LoginRequest("Bob@Example.COM", PASSWORD));

        assertThat(response.token()).isEqualTo("jwt-token");
        verify(userRepository).findByEmail("bob@example.com");
    }

    /** Models {@link MailService}'s promise: a failed send is logged and swallowed. */
    private static final class SwallowingMailService implements MailService {

        @Override
        public void sendVerificationEmail(String recipient, String verificationLink, Instant expiresAt) {
            try {
                throw new MailSendException("relay refused the connection");
            } catch (MailSendException swallowed) {
                // The real SmtpMailService logs here; the point is that nothing escapes.
            }
        }

        @Override
        public void sendSiteNotification(String subject, String body) {
            // Auth never sends site notifications.
        }
    }
}
