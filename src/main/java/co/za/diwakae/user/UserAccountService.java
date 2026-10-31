package co.za.diwakae.user;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.exception.ConflictException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * The published account seam: the only way another feature looks up, creates or authenticates a
 * {@link User}.
 *
 * <p>It owns the account rules that are not expressible as a single-row invariant: email
 * normalisation, email uniqueness (including the insert race), the timestamp written when an
 * address is verified, and the comparison of a raw password against the stored hash. Features such
 * as {@code auth} call this instead of reaching into {@link UserRepository}, {@link
 * User#getPasswordHash()} or constructing {@link User} themselves.</p>
 *
 * <p>Every method here reads or changes state of the same {@code User} aggregate through the same
 * email-normalisation rule, so this stays one class. The {@link PasswordEncoder} is injected here
 * because this feature owns the stored hash, so the comparison of a raw password never leaves the
 * package.</p>
 */
@Service
public class UserAccountService {

    private static final Logger log = LoggerFactory.getLogger(UserAccountService.class);

    /**
     * A real BCrypt hash of a throwaway value, used only so an unknown email performs the same hash
     * comparison as a known one. {@link PasswordEncoder#matches} would return early on a malformed
     * hash, which would make an unknown email measurably faster than a wrong password.
     */
    private static final String ABSENT_ACCOUNT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserAccountService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder");
    }

    /** Looks up an account by its email, normalised the same way {@link #register} normalises it. */
    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmail(normalizeEmail(email));
    }

    /** Looks up an account by its database identifier. */
    @Transactional(readOnly = true)
    public Optional<User> findById(Long id) {
        return userRepository.findById(Objects.requireNonNull(id, "id"));
    }

    /**
     * Creates an unverified account. A duplicate email is a {@link ConflictException}, whether the
     * row already existed or a concurrent insert won the race for the unique index.
     *
     * @param passwordHash an already encoded password, produced by the caller's
     *                     {@code PasswordEncoder}; use {@link #authenticate} to check a raw password
     */
    @Transactional
    public User register(String email, String name, String passwordHash, Role role) {
        String normalizedEmail = normalizeEmail(email);
        rejectDuplicateEmail(normalizedEmail);
        User account = User.createAccount(normalizedEmail, name, passwordHash, role, Instant.now());
        return saveNewAccount(account, normalizedEmail);
    }

    /**
     * Checks a raw password against the stored hash.
     *
     * <p>Returns the account only when the password matches. An unknown email and a wrong password
     * both yield {@link Optional#empty()}, and both perform one hash comparison, so the caller cannot
     * use this to tell the two apart.</p>
     *
     * @param email       the submitted address; normalised before lookup
     * @param rawPassword the submitted password; never logged or stored
     */
    @Transactional(readOnly = true)
    public Optional<User> authenticate(String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        String password = Objects.requireNonNull(rawPassword, "rawPassword");
        Optional<User> account = userRepository.findByEmail(normalizedEmail);
        String storedHash = account.map(User::getPasswordHash).orElse(ABSENT_ACCOUNT_HASH);
        boolean matches = passwordEncoder.matches(password, storedHash);
        return matches ? account : Optional.empty();
    }

    /**
     * Records that the account proved ownership of its email address and persists it. The entity
     * keeps the first proof, so calling this twice does not move the timestamp.
     */
    @Transactional
    public void markVerified(User user) {
        Objects.requireNonNull(user, "user");
        user.markVerified(Instant.now());
        userRepository.save(user);
    }

    private void rejectDuplicateEmail(String email) {
        if (userRepository.existsByEmail(email)) {
            log.warn("Registration attempt for already-registered email {}", email);
            throw new ConflictException(ErrorMessages.EMAIL_ALREADY_REGISTERED);
        }
    }

    private User saveNewAccount(User account, String email) {
        try {
            return userRepository.save(account);
        } catch (DataIntegrityViolationException e) {
            // Lost the race between existsByEmail and the insert: the unique index rejected it.
            log.warn("Registration attempt for email {} lost a race; unique constraint rejected it", email);
            throw new ConflictException(ErrorMessages.EMAIL_ALREADY_REGISTERED, e);
        }
    }

    private static String normalizeEmail(String email) {
        return Objects.requireNonNull(email, "email").trim().toLowerCase(Locale.ROOT);
    }
}
