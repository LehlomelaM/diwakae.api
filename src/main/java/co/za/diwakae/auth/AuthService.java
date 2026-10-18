package co.za.diwakae.auth;

import co.za.diwakae.auth.dto.AuthResponse;
import co.za.diwakae.auth.dto.LoginRequest;
import co.za.diwakae.auth.dto.RegisterRequest;
import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            log.warn("Registration attempt for already-registered email {}", email);
            throw new ResponseStatusException(HttpStatus.CONFLICT, ErrorMessages.EMAIL_ALREADY_REGISTERED);
        }

        User user = User.builder()
                .email(email)
                .name(request.name())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(request.role())
                .createdAt(Instant.now())
                .build();

        User savedUser;
        try {
            savedUser = userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            // Lost a race between the existsByEmail check and the insert: the unique index rejected it.
            log.warn("Registration attempt for email {} lost a race; unique constraint rejected it", email);
            throw new ResponseStatusException(HttpStatus.CONFLICT, ErrorMessages.EMAIL_ALREADY_REGISTERED);
        }

        return new AuthResponse(jwtService.generateToken(savedUser));
    }

    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());

        Optional<User> maybeUser = userRepository.findByEmail(email);
        if (maybeUser.isEmpty()) {
            log.warn("Failed login attempt for email {}", email);
            throw new BadCredentialsException(ErrorMessages.INVALID_EMAIL_OR_PASSWORD);
        }

        User user = maybeUser.get();
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            log.warn("Failed login attempt for email {}", email);
            throw new BadCredentialsException(ErrorMessages.INVALID_EMAIL_OR_PASSWORD);
        }

        return new AuthResponse(jwtService.generateToken(user));
    }

    private static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
