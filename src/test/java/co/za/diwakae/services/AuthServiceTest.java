package co.za.diwakae.services;

import co.za.diwakae.dto.AuthResponse;
import co.za.diwakae.dto.LoginRequest;
import co.za.diwakae.enums.Role;
import co.za.diwakae.models.User;
import co.za.diwakae.repositories.UserRepository;
import co.za.diwakae.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.ArgumentMatchers.any;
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
}