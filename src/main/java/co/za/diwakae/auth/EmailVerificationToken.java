package co.za.diwakae.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * A single-use email-verification token.
 *
 * <p>Only the SHA-256 hash of the token is stored; the raw token exists only inside the mailed
 * link. A token is valid until it is used, it expires, or a newer token supersedes it (issuing a
 * token marks every outstanding token for the same user as used). The entity owns the two
 * invariants that matter: a token is never un-used, and expiry is checked against a supplied
 * instant rather than the wall clock so callers stay deterministic.</p>
 *
 * <p>There is deliberately no {@code @OneToMany} on {@link co.za.diwakae.user.User}: tokens are
 * queried by {@code user_id}, so the user aggregate does not grow with verification state.</p>
 */
@Entity
@Table(name = "email_verification_tokens")
public class EmailVerificationToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "token_hash", nullable = false, unique = true, updatable = false)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected EmailVerificationToken() {
        // Required by JPA.
    }

    public EmailVerificationToken(Long userId, String tokenHash, Instant expiresAt, Instant createdAt) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.tokenHash = Objects.requireNonNull(tokenHash, "tokenHash");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(Objects.requireNonNull(now, "now"));
    }

    /**
     * Burns the token. Repeated calls keep the first timestamp: a token can be used once and never
     * becomes usable again.
     */
    public void markUsed(Instant usedAt) {
        Objects.requireNonNull(usedAt, "usedAt");
        if (this.usedAt == null) {
            this.usedAt = usedAt;
        }
    }
}
