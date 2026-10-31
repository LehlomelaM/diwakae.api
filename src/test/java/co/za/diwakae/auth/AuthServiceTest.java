package co.za.diwakae.auth;

import co.za.diwakae.auth.VerificationTokenService.IssuedVerificationToken;
import co.za.diwakae.auth.dto.AuthResponse;
import co.za.diwakae.auth.dto.LoginRequest;
import co.za.diwakae.auth.dto.MessageResponse;
import co.za.diwakae.auth.dto.RegisterRequest;
import co.za.diwakae.auth.dto.ResendVerificationRequest;
import co.za.diwakae.auth.dto.VerifyRequest;
import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.exception.ConflictException;
import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.mail.DeliveryOutcome;
import co.za.diwakae.mail.MailService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserAccountService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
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
    private UserAccountService accountService;

    @Mock
    private CredentialsVerifier credentialsVerifier;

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
        authService = new AuthService(accountService, credentialsVerifier, passwordEncoder, jwtService,
                verificationTokenService, mailService, BASE_URL);
    }

    private User user() {
        return User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .name(NAME)
                .passwordHash(HASH)
                .role(Role.VENUE)
                .build();
    }

    private User verifiedUser() {
        User user = user();
        user.markVerified(Instant.now());
        return user;
    }

    private void stubNewAccount(User saved, Role role) {
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(accountService.register(EMAIL, saved.getName(), HASH, role)).willReturn(saved);
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));
    }

    // ########### LOGIN ##########################

    @Test
    void login_returnsTokenForAccountTheCredentialVerifierAccepts() {
        User user = verifiedUser();
        given(credentialsVerifier.verify(EMAIL, PASSWORD)).willReturn(user);
        given(jwtService.generateToken(user)).willReturn("jwt-token");

        AuthResponse response = authService.login(new LoginRequest(EMAIL, PASSWORD));

        assertThat(response.token()).isEqualTo("jwt-token");
        verify(credentialsVerifier).verify(EMAIL, PASSWORD);
        verify(jwtService).generateToken(user);
    }

    // ########### REGISTER ##########################

    @Test
    void register_createsUnverifiedAccountThroughTheAccountSeamAndMailsVerification() {
        User saved = user();
        stubNewAccount(saved, Role.VENUE);

        MessageResponse response = authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");
        verify(accountService).register(EMAIL, NAME, HASH, Role.VENUE);
        verify(verificationTokenService).issue(USER_ID);
        verify(mailService).sendVerificationEmail(
                EMAIL,
                BASE_URL + "/verify-email?token=" + RAW_TOKEN,
                EXPIRES_AT);
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void register_passesNullNameForUserWithoutName() {
        User saved = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .passwordHash(HASH)
                .role(Role.USER)
                .build();
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(accountService.register(eq(EMAIL), isNull(), eq(HASH), eq(Role.USER))).willReturn(saved);
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));

        authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.USER, null));

        verify(accountService).register(eq(EMAIL), isNull(), eq(HASH), eq(Role.USER));
    }

    @Test
    void register_propagates409WhenEmailAlreadyExists() {
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(accountService.register(EMAIL, NAME, HASH, Role.VENUE))
                .willThrow(new ConflictException(ErrorMessages.EMAIL_ALREADY_REGISTERED));

        assertThatThrownBy(() -> authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .isInstanceOfSatisfying(ConflictException.class, ex ->
                        assertThat(ex.getMessage()).isEqualTo(ErrorMessages.EMAIL_ALREADY_REGISTERED));

        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void register_preservesTheCauseWhenTheAccountSeamReportsADuplicateRace() {
        DataIntegrityViolationException uniqueViolation =
                new DataIntegrityViolationException("duplicate key value violates unique constraint");
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(accountService.register(EMAIL, NAME, HASH, Role.VENUE))
                .willThrow(new ConflictException(ErrorMessages.EMAIL_ALREADY_REGISTERED, uniqueViolation));

        assertThatThrownBy(() -> authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .isInstanceOfSatisfying(ConflictException.class, ex -> {
                    assertThat(ex.getMessage()).isEqualTo(ErrorMessages.EMAIL_ALREADY_REGISTERED);
                    assertThat(ex.getCause()).isSameAs(uniqueViolation);
                });

        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void register_completesWhenMailIsReportedAsFailed() {
        stubNewAccount(user(), Role.VENUE);
        given(mailService.sendVerificationEmail(eq(EMAIL), anyString(), any()))
                .willReturn(DeliveryOutcome.FAILED);

        assertThatCode(() -> authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .doesNotThrowAnyException();

        verify(accountService).register(EMAIL, NAME, HASH, Role.VENUE);
        verify(verificationTokenService).issue(USER_ID);
    }

    // ########### VERIFY ##########################

    @Test
    void verify_returnsTokenAndMarksUserVerified() {
        EmailVerificationToken token = new EmailVerificationToken(USER_ID, "hash", EXPIRES_AT, Instant.now());
        User user = user();
        given(verificationTokenService.consume(RAW_TOKEN)).willReturn(Optional.of(token));
        given(accountService.findById(USER_ID)).willReturn(Optional.of(user));
        given(jwtService.generateToken(user)).willReturn("jwt-token");
        doAnswer(invocation -> {
            User verified = invocation.getArgument(0);
            verified.markVerified(Instant.now());
            return null;
        }).when(accountService).markVerified(user);

        AuthResponse response = authService.verify(new VerifyRequest(RAW_TOKEN));

        assertThat(response.token()).isEqualTo("jwt-token");
        assertThat(user.isVerified()).isTrue();
        assertThat(user.getVerifiedAt()).isNotNull();

        verify(accountService).markVerified(user);
        verify(verificationTokenService).invalidateOutstanding(USER_ID);
    }

    @Test
    void verify_returns400ForUnknownToken() {
        given(verificationTokenService.consume(RAW_TOKEN)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verify(new VerifyRequest(RAW_TOKEN)))
                .isInstanceOfSatisfying(InvalidRequestException.class, ex ->
                        assertThat(ex.getMessage()).isEqualTo("Invalid or expired verification token"));

        verify(accountService, never()).findById(any());
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void verify_returns400WhenUserNoLongerExists() {
        EmailVerificationToken token = new EmailVerificationToken(USER_ID, "hash", EXPIRES_AT, Instant.now());
        given(verificationTokenService.consume(RAW_TOKEN)).willReturn(Optional.of(token));
        given(accountService.findById(USER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verify(new VerifyRequest(RAW_TOKEN)))
                .isInstanceOf(InvalidRequestException.class);

        verify(jwtService, never()).generateToken(any(User.class));
    }

    // ########### RESEND ##########################

    @Test
    void resend_returnsSameMessageForUnknownEmailAndSendsNothing() {
        given(accountService.findByEmail(EMAIL)).willReturn(Optional.empty());

        MessageResponse response = authService.resend(new ResendVerificationRequest(EMAIL));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");
        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void resend_doesNotResendToAVerifiedAccount() {
        given(accountService.findByEmail(EMAIL)).willReturn(Optional.of(verifiedUser()));

        MessageResponse response = authService.resend(new ResendVerificationRequest(EMAIL));

        assertThat(response.message()).isEqualTo("Check your email to verify your account");
        verify(verificationTokenService, never()).issue(any());
        verify(mailService, never()).sendVerificationEmail(any(), any(), any());
    }

    @Test
    void resend_issuesFreshTokenForUnverifiedAccount() {
        given(accountService.findByEmail(EMAIL)).willReturn(Optional.of(user()));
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
    void resend_completesWhenMailIsReportedAsFailed() {
        given(accountService.findByEmail(EMAIL)).willReturn(Optional.of(user()));
        given(verificationTokenService.issue(USER_ID))
                .willReturn(new IssuedVerificationToken(RAW_TOKEN, EXPIRES_AT));
        given(mailService.sendVerificationEmail(eq(EMAIL), anyString(), any()))
                .willReturn(DeliveryOutcome.FAILED);

        assertThatCode(() -> authService.resend(new ResendVerificationRequest(EMAIL)))
                .doesNotThrowAnyException();

        verify(verificationTokenService).issue(USER_ID);
    }
}
