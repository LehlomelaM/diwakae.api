package co.za.diwakae.auth;

import co.za.diwakae.auth.VerificationTokenService.IssuedVerificationToken;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class VerificationTokenServiceTest {

    private static final long USER_ID = 10L;
    private static final String RAW_TOKEN = "the-raw-token-from-the-link";
    private static final Instant FUTURE = Instant.now().plus(Duration.ofHours(1));

    @Mock
    private EmailVerificationTokenRepository repository;

    private VerificationTokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new VerificationTokenService(repository);
    }

    @Test
    void issue_storesOnlyTheSha256HashAndReturnsTheRawToken() {
        given(repository.findByUserIdAndUsedAtIsNull(USER_ID)).willReturn(List.of());
        given(repository.save(any(EmailVerificationToken.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        IssuedVerificationToken issued = tokenService.issue(USER_ID);

        ArgumentCaptor<EmailVerificationToken> captor =
                ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(repository).save(captor.capture());

        EmailVerificationToken saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getTokenHash()).matches("[0-9a-f]{64}");
        assertThat(saved.getTokenHash()).isNotEqualTo(issued.rawToken());
        assertThat(saved.getTokenHash()).isEqualTo(sha256Hex(issued.rawToken()));
        assertThat(issued.rawToken()).matches("[A-Za-z0-9_-]{43}");
        assertThat(saved.getExpiresAt()).isEqualTo(issued.expiresAt());
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.isUsed()).isFalse();
    }

    @Test
    void issue_expiresTheTokenAfterTwentyFourHours() {
        given(repository.findByUserIdAndUsedAtIsNull(USER_ID)).willReturn(List.of());
        given(repository.save(any(EmailVerificationToken.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        Instant before = Instant.now();
        IssuedVerificationToken issued = tokenService.issue(USER_ID);

        assertThat(issued.expiresAt()).isBetween(
                before.plus(Duration.ofHours(24)).minusSeconds(1),
                before.plus(Duration.ofHours(24)).plusSeconds(1));
    }

    @Test
    void issue_supersedesOutstandingTokens() {
        EmailVerificationToken older = new EmailVerificationToken(
                USER_ID, "older-hash", FUTURE, Instant.now().minus(Duration.ofHours(1)));
        given(repository.findByUserIdAndUsedAtIsNull(USER_ID))
                .willReturn(new ArrayList<>(List.of(older)));
        given(repository.save(any(EmailVerificationToken.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        tokenService.issue(USER_ID);

        assertThat(older.isUsed()).isTrue();
        verify(repository).saveAll(List.of(older));
    }

    @Test
    void consume_returnsTokenByHashAndBurnsIt() {
        EmailVerificationToken token = new EmailVerificationToken(USER_ID, sha256Hex(RAW_TOKEN), FUTURE, Instant.now());
        given(repository.findByTokenHashForUpdate(sha256Hex(RAW_TOKEN))).willReturn(Optional.of(token));
        given(repository.findTopByUserIdOrderByCreatedAtDescIdDesc(USER_ID)).willReturn(Optional.of(token));
        given(repository.save(token)).willReturn(token);

        Optional<EmailVerificationToken> consumed = tokenService.consume(RAW_TOKEN);

        assertThat(consumed).contains(token);
        assertThat(token.isUsed()).isTrue();
        verify(repository).save(token);
    }

    @Test
    void consume_rejectsUnknownToken() {
        given(repository.findByTokenHashForUpdate(anyString())).willReturn(Optional.empty());

        assertThat(tokenService.consume(RAW_TOKEN)).isEmpty();

        verify(repository, never()).save(any());
    }

    @Test
    void consume_rejectsExpiredToken() {
        EmailVerificationToken expired = new EmailVerificationToken(
                USER_ID, sha256Hex(RAW_TOKEN), Instant.now().minusSeconds(1), Instant.now().minus(Duration.ofHours(25)));
        given(repository.findByTokenHashForUpdate(sha256Hex(RAW_TOKEN))).willReturn(Optional.of(expired));

        assertThat(tokenService.consume(RAW_TOKEN)).isEmpty();

        assertThat(expired.isUsed()).isFalse();
        verify(repository, never()).save(any());
    }

    @Test
    void consume_rejectsAlreadyUsedToken() {
        EmailVerificationToken used = new EmailVerificationToken(USER_ID, sha256Hex(RAW_TOKEN), FUTURE, Instant.now());
        used.markUsed(Instant.now().minusSeconds(30));
        given(repository.findByTokenHashForUpdate(sha256Hex(RAW_TOKEN))).willReturn(Optional.of(used));

        assertThat(tokenService.consume(RAW_TOKEN)).isEmpty();

        verify(repository, never()).save(any());
    }

    @Test
    void consume_rejectsSupersededToken() {
        Instant createdAt = Instant.now().minus(Duration.ofHours(1));
        EmailVerificationToken superseded =
                new EmailVerificationToken(USER_ID, sha256Hex(RAW_TOKEN), FUTURE, createdAt);
        EmailVerificationToken newest =
                new EmailVerificationToken(USER_ID, "newest-hash", FUTURE, createdAt.plusSeconds(30));
        given(repository.findByTokenHashForUpdate(sha256Hex(RAW_TOKEN))).willReturn(Optional.of(superseded));
        given(repository.findTopByUserIdOrderByCreatedAtDescIdDesc(USER_ID)).willReturn(Optional.of(newest));

        assertThat(tokenService.consume(RAW_TOKEN)).isEmpty();

        assertThat(superseded.isUsed()).isFalse();
        verify(repository, never()).save(any());
    }

    @Test
    void consume_rejectsNullAndBlankWithoutTouchingTheRepository() {
        assertThat(tokenService.consume(null)).isEmpty();
        assertThat(tokenService.consume("   ")).isEmpty();

        verifyNoInteractions(repository);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 must be provided by the JDK", e);
        }
    }
}
