package co.za.diwakae.auth;

import co.za.diwakae.auth.dto.AuthResponse;
import co.za.diwakae.auth.dto.LoginRequest;
import co.za.diwakae.auth.dto.RegisterRequest;
import co.za.diwakae.common.ErrorMessages;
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
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    private static final String EMAIL = "venue@example.com";
    private static final String PASSWORD = "secret123";
    private static final String NAME = "The Venue";
    private static final String HASH = "$2a$10$hashedpassword";

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    private User user() {
        return User.builder()
                .id(1L)
                .email(EMAIL)
                .passwordHash(HASH)
                .role(Role.VENUE)
                .build();
    }

    @Test
    void login_returnsTokenForValidCredentials() {
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user()));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(true);
        given(jwtService.generateToken(any(User.class))).willReturn("jwt-token");

        AuthResponse response = authService.login(new LoginRequest(EMAIL, PASSWORD));

        assertThat(response.token()).isEqualTo("jwt-token");
        verify(jwtService).generateToken(any(User.class));
    }

    @Test
    void login_throws401ForUnknownEmail() {
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(BadCredentialsException.class);

        verify(passwordEncoder, never()).matches(any(), any());
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void login_throws401ForWrongPassword() {
        given(userRepository.findByEmail(EMAIL)).willReturn(Optional.of(user()));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(BadCredentialsException.class);

        verify(jwtService, never()).generateToken(any(User.class));
    }

    // ########### REGISTER ##########################
    @Test
    void register_returnsTokenAndPersistsUser() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(jwtService.generateToken(any(User.class))).willReturn("jwt-token");

        AuthResponse response = authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME));

        assertThat(response.token()).isEqualTo("jwt-token");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());

        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getName()).isEqualTo(NAME);
        assertThat(saved.getPasswordHash()).isEqualTo(HASH);
        assertThat(saved.getRole()).isEqualTo(Role.VENUE);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getId()).isNull();

        verify(jwtService).generateToken(any(User.class));
    }

    @Test
    void register_persistsNullNameForUserWithoutName() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(jwtService.generateToken(any(User.class))).willReturn("jwt-token");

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
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void register_throws409WhenSaveViolatesUniqueConstraint() {
        given(userRepository.existsByEmail(EMAIL)).willReturn(false);
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(userRepository.save(any(User.class)))
                .willThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        assertThatThrownBy(() -> authService.register(new RegisterRequest(EMAIL, PASSWORD, Role.VENUE, NAME)))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode().value()).isEqualTo(409);
                    assertThat(ex.getReason()).isEqualTo(ErrorMessages.EMAIL_ALREADY_REGISTERED);
                });

        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void register_normalizesEmailBeforeCheckingAndSaving() {
        given(userRepository.existsByEmail("bob@example.com")).willReturn(false);
        given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(jwtService.generateToken(any(User.class))).willReturn("jwt-token");

        authService.register(new RegisterRequest("  Bob@Example.COM ", PASSWORD, Role.USER, null));

        verify(userRepository).existsByEmail("bob@example.com");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("bob@example.com");
    }

    @Test
    void login_normalizesEmailBeforeLookup() {
        User bob = User.builder()
                .id(2L)
                .email("bob@example.com")
                .passwordHash(HASH)
                .role(Role.USER)
                .build();
        given(userRepository.findByEmail("bob@example.com")).willReturn(Optional.of(bob));
        given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(true);
        given(jwtService.generateToken(bob)).willReturn("jwt-token");

        AuthResponse response = authService.login(new LoginRequest("Bob@Example.COM", PASSWORD));

        assertThat(response.token()).isEqualTo("jwt-token");
        verify(userRepository).findByEmail("bob@example.com");
    }
}