package co.za.diwakae.auth;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Issues, supersedes and consumes email-verification tokens.
 *
 * <p>A token is 32 bytes from {@link SecureRandom}, base64url-encoded for the link. Only its
 * SHA-256 hex digest is persisted. Tokens live for 24 hours. Issuing a token marks every
 * outstanding token for the user as used, so exactly the newest token works; consuming a token
 * marks it used in the same transaction as the verification, so it cannot be replayed.</p>
 *
 * <p>The raw token and the hash are never logged.</p>
 */
@Service
public class VerificationTokenService {

    static final Duration TOKEN_LIFETIME = Duration.ofHours(24);
    private static final int TOKEN_BYTES = 32;
    private static final String HASH_ALGORITHM = "SHA-256";

    private final EmailVerificationTokenRepository repository;
    private final SecureRandom secureRandom;

    public VerificationTokenService(EmailVerificationTokenRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.secureRandom = new SecureRandom();
    }

    /**
     * Supersedes every outstanding token for the user and persists a fresh one.
     *
     * @return the raw token to put in the link and the moment it stops working
     */
    @Transactional
    public IssuedVerificationToken issue(Long userId) {
        Objects.requireNonNull(userId, "userId");
        Instant now = Instant.now();
        invalidateOutstanding(userId, now);

        String rawToken = generateRawToken();
        Instant expiresAt = now.plus(TOKEN_LIFETIME);
        repository.save(new EmailVerificationToken(userId, hash(rawToken), expiresAt, now));
        return new IssuedVerificationToken(rawToken, expiresAt);
    }

    /**
     * Looks the token up by hash and burns it if it is unused and unexpired.
     *
     * @return the consumed row, or empty for an unknown, blank, used, expired or superseded token
     */
    @Transactional
    public Optional<EmailVerificationToken> consume(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        Optional<EmailVerificationToken> found = repository.findByTokenHashForUpdate(hash(rawToken));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        EmailVerificationToken token = found.get();
        if (token.isUsed() || token.isExpired(now) || !isNewest(token)) {
            return Optional.empty();
        }
        token.markUsed(now);
        return Optional.of(repository.save(token));
    }

    /**
     * Only the newest row for a user may verify. The two queries run in one persistence context,
     * so the newest row and the looked-up row are the same managed instance when the token really
     * is the newest; identity avoids comparing null ids on unsaved test rows.
     */
    private boolean isNewest(EmailVerificationToken token) {
        return repository.findTopByUserIdOrderByCreatedAtDescIdDesc(token.getUserId())
                .map(newest -> newest == token)
                .orElse(false);
    }

    /** Marks every unused token for the user as used; used by verify after one token succeeds. */
    @Transactional
    public void invalidateOutstanding(Long userId) {
        invalidateOutstanding(userId, Instant.now());
    }

    private void invalidateOutstanding(Long userId, Instant usedAt) {
        List<EmailVerificationToken> outstanding = repository.findByUserIdAndUsedAtIsNull(userId);
        for (EmailVerificationToken token : outstanding) {
            token.markUsed(usedAt);
        }
        repository.saveAll(outstanding);
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(HASH_ALGORITHM + " must be provided by the JDK", e);
        }
    }

    /** The raw token and expiry handed to the mail layer; never persisted. */
    public record IssuedVerificationToken(String rawToken, Instant expiresAt) {

        public IssuedVerificationToken {
            Objects.requireNonNull(rawToken, "rawToken");
            Objects.requireNonNull(expiresAt, "expiresAt");
        }
    }
}
