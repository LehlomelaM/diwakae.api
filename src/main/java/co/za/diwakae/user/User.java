package co.za.diwakae.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * One registered account: a venue owner or a browsing user.
 *
 * <p>The entity owns the account invariants and nothing else: no mail, no HTTP, no verification
 * workflow. A new account is created through {@link #createAccount(String, String, String, Role,
 * Instant)}; {@link #builder()} exists only to rehydrate a known account (persistence, tests,
 * throwaway principals) and does not enforce the creation-time invariants.</p>
 *
 * <p>{@code name} is the public display name, required for a {@link Role#VENUE} account and
 * optional for a {@link Role#USER}.</p>
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "name")
    private String name;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * When the account proved ownership of its email address; {@code null} until then.
     * Hibernate maps {@link Instant} to {@code TIMESTAMP_UTC}, which the PostgreSQL
     * dialect renders as {@code timestamp with time zone}, matching {@code verified_at}
     * in V6 and keeping {@code ddl-auto=validate} happy.
     */
    @Column(name = "verified_at")
    private Instant verifiedAt;

    /** Required by JPA; not for application code. */
    protected User() {
    }

    private User(Long id,
                 String email,
                 String name,
                 String passwordHash,
                 Role role,
                 Instant createdAt,
                 Instant verifiedAt) {
        this.id = id;
        this.email = Objects.requireNonNull(email, "email must not be null");
        this.name = name;
        this.passwordHash = passwordHash;
        this.role = Objects.requireNonNull(role, "role must not be null");
        this.createdAt = createdAt;
        this.verifiedAt = verifiedAt;
    }

    /**
     * Creates a new, unverified account and enforces every creation-time invariant of the
     * {@code users} row: a non-blank email and password hash, a role, a creation timestamp, and a
     * display name for a {@link Role#VENUE} account.
     *
     * <p>The caller normalises the email; uniqueness is enforced by the database and checked by
     * {@link UserAccountService#register(String, String, String, Role)}.</p>
     *
     * @throws IllegalArgumentException when an invariant is broken
     */
    public static User createAccount(String email,
                                     String name,
                                     String passwordHash,
                                     Role role,
                                     Instant createdAt) {
        String validEmail = requireText(email, "email");
        String validPasswordHash = requireText(passwordHash, "passwordHash");
        Objects.requireNonNull(role, "role must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        requireDisplayNameForVenue(role, name);
        return new User(null, validEmail, name, validPasswordHash, role, createdAt, null);
    }

    /**
     * Starts a builder for an account that already exists. See the class comment: creation-time
     * invariants are enforced by {@link #createAccount(String, String, String, Role, Instant)}, not
     * here.
     */
    public static Builder builder() {
        return new Builder();
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getName() {
        return name;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public boolean isVerified() {
        return verifiedAt != null;
    }

    /**
     * Records the moment the account proved ownership of its email address. The first proof wins:
     * verifying an already-verified account leaves the stored timestamp unchanged.
     */
    public void markVerified(Instant timestamp) {
        Objects.requireNonNull(timestamp, "timestamp must not be null");
        if (verifiedAt == null) {
            verifiedAt = timestamp;
        }
    }

    /**
     * Assigns the database identifier to a newly saved account. Kept public because persistence
     * stubs outside this package compile against it.
     */
    public void setId(Long id) {
        this.id = id;
    }

    private static void requireDisplayNameForVenue(Role role, String name) {
        if (role == Role.VENUE && (name == null || name.isBlank())) {
            throw new IllegalArgumentException("name is required for a VENUE account");
        }
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    /** Mutable builder for {@link User}; see {@link #builder()} for what it does not enforce. */
    public static final class Builder {

        private Long id;
        private String email;
        private String name;
        private String passwordHash;
        private Role role;
        private Instant createdAt;
        private Instant verifiedAt;

        private Builder() {
        }

        public Builder id(Long id) {
            this.id = id;
            return this;
        }

        public Builder email(String email) {
            this.email = email;
            return this;
        }

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder passwordHash(String passwordHash) {
            this.passwordHash = passwordHash;
            return this;
        }

        public Builder role(Role role) {
            this.role = role;
            return this;
        }

        public Builder createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public Builder verifiedAt(Instant verifiedAt) {
            this.verifiedAt = verifiedAt;
            return this;
        }

        public User build() {
            return new User(id, email, name, passwordHash, role, createdAt, verifiedAt);
        }
    }
}
