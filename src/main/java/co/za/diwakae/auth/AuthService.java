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
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final String CHECK_EMAIL_MESSAGE = "Check your email to verify your account";
    private static final String INVALID_VERIFICATION_TOKEN_MESSAGE = "Invalid or expired verification token";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final VerificationTokenService verificationTokenService;
    private final MailService mailService;
    private final String webBaseUrl;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       VerificationTokenService verificationTokenService,
                       MailService mailService,
                       @Value("${app.web.base-url}") String webBaseUrl) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder");
        this.jwtService = Objects.requireNonNull(jwtService, "jwtService");
        this.verificationTokenService = Objects.requireNonNull(verificationTokenService, "verificationTokenService");
        this.mailService = Objects.requireNonNull(mailService, "mailService");
        this.webBaseUrl = stripTrailingSlash(Objects.requireNonNull(webBaseUrl, "webBaseUrl"));
    }

    /**
     * Creates an unverified account and mails a verification link. Returns a message only: no JWT
     * is issued until the address is verified. A duplicate email is the one enumeration signal the
     * product keeps, so it still returns 409.
     */
    @Transactional
    public MessageResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        rejectDuplicateEmail(email);
        User savedUser = saveNewUser(email, request);
        sendVerificationEmail(savedUser);
        return new MessageResponse(CHECK_EMAIL_MESSAGE);
    }

    /**
     * Exchanges a verification token for a JWT. The token is looked up by hash and burned in the
     * same transaction as the verification, and every other outstanding token for the user is
     * burned too, so a replayed or superseded token fails.
     */
    @Transactional
    public AuthResponse verify(VerifyRequest request) {
        EmailVerificationToken token = verificationTokenService.consume(request.token())
                .orElseThrow(AuthService::invalidVerificationToken);
        User user = userRepository.findById(token.getUserId())
                .orElseThrow(AuthService::invalidVerificationToken);

        user.markVerified(Instant.now());
        userRepository.save(user);
        verificationTokenService.invalidateOutstanding(user.getId());

        return new AuthResponse(jwtService.generateToken(user));
    }

    /**
     * Always answers with the same message. Only an existing, unverified account gets a fresh
     * token and mail; a verified or unknown address is a silent no-op so the endpoint cannot be
     * used to enumerate accounts.
     */
    @Transactional
    public MessageResponse resend(ResendVerificationRequest request) {
        String email = normalizeEmail(request.email());
        Optional<User> maybeUser = userRepository.findByEmail(email);
        if (maybeUser.isPresent() && !maybeUser.get().isVerified()) {
            sendVerificationEmail(maybeUser.get());
        }
        return new MessageResponse(CHECK_EMAIL_MESSAGE);
    }

    /**
     * Wrong email or password is 401. A correct password on an unverified account is 403 with a
     * distinct message: the caller already proved they own the password, so the account state can
     * be revealed safely.
     */
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> failedLogin(email));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw failedLogin(email);
        }
        if (!user.isVerified()) {
            throw new EmailNotVerifiedException();
        }

        return new AuthResponse(jwtService.generateToken(user));
    }

    private void rejectDuplicateEmail(String email) {
        if (userRepository.existsByEmail(email)) {
            log.warn("Registration attempt for already-registered email {}", email);
            throw new ResponseStatusException(HttpStatus.CONFLICT, ErrorMessages.EMAIL_ALREADY_REGISTERED);
        }
    }

    private User saveNewUser(String email, RegisterRequest request) {
        User user = User.builder()
                .email(email)
                .name(request.name())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(request.role())
                .createdAt(Instant.now())
                .build();
        try {
            return userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            // Lost a race between the existsByEmail check and the insert: the unique index rejected it.
            log.warn("Registration attempt for email {} lost a race; unique constraint rejected it", email);
            throw new ResponseStatusException(HttpStatus.CONFLICT, ErrorMessages.EMAIL_ALREADY_REGISTERED, e);
        }
    }

    private void sendVerificationEmail(User user) {
        IssuedVerificationToken issued = verificationTokenService.issue(user.getId());
        mailService.sendVerificationEmail(user.getEmail(), verificationLink(issued.rawToken()), issued.expiresAt());
    }

    private String verificationLink(String rawToken) {
        return webBaseUrl + "/verify-email?token=" + rawToken;
    }

    private static BadCredentialsException failedLogin(String email) {
        log.warn("Failed login attempt for email {}", email);
        return new BadCredentialsException(ErrorMessages.INVALID_EMAIL_OR_PASSWORD);
    }

    private static ResponseStatusException invalidVerificationToken() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_VERIFICATION_TOKEN_MESSAGE);
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String normalizeEmail(String email) {
        return Objects.requireNonNull(email, "email").trim().toLowerCase(Locale.ROOT);
    }
}
