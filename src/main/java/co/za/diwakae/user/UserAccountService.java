package co.za.diwakae.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
    private final TransactionTemplate insertTransactionTemplate;

    public UserAccountService(UserRepository userRepository,
                              PasswordEncoder passwordEncoder,
                              PlatformTransactionManager transactionManager) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder");
        this.insertTransactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager"));
        this.insertTransactionTemplate.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
     * Creates an unverified account, or reports that the address is already registered.
     *
     * <p>Returns the created account when the insert succeeds. When the address already exists,
     * whether the row was there before or a concurrent insert won the race for the unique index,
     * returns {@link Optional#empty()} and creates or changes nothing. The caller cannot tell a new
     * signup from an existing address; that is deliberate, so registration cannot be used to
     * discover which addresses have accounts.</p>
     *
     * <p>The insert runs in its own {@link TransactionDefinition#PROPAGATION_REQUIRES_NEW}
     * transaction, suspended from the caller's transaction. A unique-constraint violation then rolls
     * back only that attempt, so the caller's transaction is not poisoned and the commit cannot fail
     * with {@code UnexpectedRollbackException}. A {@link TransactionTemplate} is used instead of
     * {@code @Transactional} on a private helper because a self-invoked annotated method bypasses the
     * Spring proxy, and it matches the explicit transaction style used by {@code EventService}. No
     * other row is written in that transaction, so a rollback loses only the failed insert.</p>
     *
     * @param passwordHash an already encoded password, produced by the caller's
     *                     {@code PasswordEncoder}; use {@link #authenticate} to check a raw password
     * @return the new account, or empty when the address was already registered
     */
    @Transactional
    public Optional<User> register(String email, String name, String passwordHash, Role role) {
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            log.info("registration for an existing address");
            return Optional.empty();
        }
        User account = User.createAccount(normalizedEmail, name, passwordHash, role, Instant.now());
        try {
            User saved = insertTransactionTemplate.execute(status -> userRepository.save(account));
            return Optional.of(Objects.requireNonNull(saved, "saved account"));
        } catch (DataIntegrityViolationException e) {
            // Lost the race between existsByEmail and the insert: the unique index rejected it.
            log.warn("unique constraint rejected a concurrent insert");
            return Optional.empty();
        }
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

    private static String normalizeEmail(String email) {
        return Objects.requireNonNull(email, "email").trim().toLowerCase(Locale.ROOT);
    }
}
