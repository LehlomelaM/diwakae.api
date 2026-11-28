package co.za.diwakae.auth;

import co.za.diwakae.auth.VerificationTokenService.IssuedVerificationToken;
import co.za.diwakae.auth.dto.AuthResponse;
import co.za.diwakae.auth.dto.LoginRequest;
import co.za.diwakae.auth.dto.MessageResponse;
import co.za.diwakae.auth.dto.RegisterRequest;
import co.za.diwakae.auth.dto.ResendVerificationRequest;
import co.za.diwakae.auth.dto.VerifyRequest;
import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.mail.MailService;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserAccountService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;

/**
 * The auth application service: it sequences account lookup/creation, credential checking, token
 * issuance and verification mail, and returns response records.
 *
 * <p>Credential policy lives in {@link CredentialsVerifier}, verification-token storage in
 * {@link VerificationTokenService}, JWT signing in {@link JwtService}, and account persistence in
 * {@link UserAccountService}. This class only orchestrates those collaborators.</p>
 */
@Service
public class AuthService {

    private static final String CHECK_EMAIL_MESSAGE = "Check your email to verify your account";
    private static final String INVALID_VERIFICATION_TOKEN_MESSAGE = "Invalid or expired verification token";

    private final UserAccountService accountService;
    private final CredentialsVerifier credentialsVerifier;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final VerificationTokenService verificationTokenService;
    private final MailService mailService;
    private final AuthRateLimits rateLimits;
    private final String webBaseUrl;

    public AuthService(UserAccountService accountService,
                       CredentialsVerifier credentialsVerifier,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       VerificationTokenService verificationTokenService,
                       MailService mailService,
                       AuthRateLimits rateLimits,
                       @Value("${app.web.base-url}") String webBaseUrl) {
        this.accountService = Objects.requireNonNull(accountService, "accountService");
        this.credentialsVerifier = Objects.requireNonNull(credentialsVerifier, "credentialsVerifier");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder");
        this.jwtService = Objects.requireNonNull(jwtService, "jwtService");
        this.verificationTokenService = Objects.requireNonNull(verificationTokenService, "verificationTokenService");
        this.mailService = Objects.requireNonNull(mailService, "mailService");
        this.rateLimits = Objects.requireNonNull(rateLimits, "rateLimits");
        this.webBaseUrl = stripTrailingSlash(Objects.requireNonNull(webBaseUrl, "webBaseUrl"));
    }

    /**
     * Creates an unverified account and mails a verification link. Returns a message only: no JWT
     * is issued until the address is verified. A new account and an address that is already
     * registered get the identical response and status; the existing-address branch writes nothing
     * and sends no mail, so registration cannot be used to discover which addresses have accounts.
     */
    @Transactional
    public MessageResponse register(RegisterRequest request, String clientIp) {
        rateLimits.requireRegisterAllowed(clientIp);
        String passwordHash = passwordEncoder.encode(request.password());
        accountService.register(request.email(), request.name(), passwordHash, request.role())
                .ifPresent(this::sendVerificationEmail);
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
        User user = accountService.findById(token.getUserId())
                .orElseThrow(AuthService::invalidVerificationToken);

        accountService.markVerified(user);
        verificationTokenService.invalidateOutstanding(user.getId());

        return new AuthResponse(jwtService.generateToken(user));
    }

    /**
     * Always answers with the same message. Only an existing, unverified account gets a fresh
     * token and mail; a verified or unknown address is a silent no-op so the endpoint cannot be
     * used to enumerate accounts.
     */
    @Transactional
    public MessageResponse resend(ResendVerificationRequest request, String clientIp) {
        rateLimits.requireResendAllowed(clientIp, request.email());
        Optional<User> maybeUser = accountService.findByEmail(request.email());
        if (maybeUser.isPresent() && !maybeUser.get().isVerified()) {
            sendVerificationEmail(maybeUser.get());
        }
        return new MessageResponse(CHECK_EMAIL_MESSAGE);
    }

    /** Wrong email or password is 401; a correct password on an unverified account is 403. */
    public AuthResponse login(LoginRequest request, String clientIp) {
        rateLimits.requireLoginAllowed(clientIp, request.email());
        User user = credentialsVerifier.verify(request.email(), request.password());
        return new AuthResponse(jwtService.generateToken(user));
    }

    private void sendVerificationEmail(User user) {
        IssuedVerificationToken issued = verificationTokenService.issue(user.getId());
        mailService.sendVerificationEmail(user.getEmail(), verificationLink(issued.rawToken()), issued.expiresAt());
    }

    private String verificationLink(String rawToken) {
        return webBaseUrl + "/verify-email?token=" + rawToken;
    }

    private static InvalidRequestException invalidVerificationToken() {
        return new InvalidRequestException(INVALID_VERIFICATION_TOKEN_MESSAGE);
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
