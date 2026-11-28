package co.za.diwakae.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAccountServiceTest {

    private static final String EMAIL = "owner@example.com";
    private static final String NAME = "Cape Town Jazz Club";
    private static final String HASH = "$2a$10$hashedpassword";
    private static final String RAW_PASSWORD = "Secret123!";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private UserAccountService userAccountService;

    @BeforeEach
    void setUp() {
        userAccountService = new UserAccountService(
                userRepository, passwordEncoder, new NoOpTransactionManager());
    }

    /** Runs TransactionTemplate callbacks immediately; commit/rollback are no-ops for unit tests. */
    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus transactionStatus) {
        }

        @Override
        public void rollback(TransactionStatus transactionStatus) {
        }
    }

    @Test
    void register_savesAVenueAccount() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = userAccountService.register(EMAIL, NAME, HASH, Role.VENUE).orElseThrow();

        assertThat(registered.getEmail()).isEqualTo(EMAIL);
        assertThat(registered.getName()).isEqualTo(NAME);
        assertThat(registered.getPasswordHash()).isEqualTo(HASH);
        assertThat(registered.getRole()).isEqualTo(Role.VENUE);
    }

    @Test
    void register_startsTheAccountUnverified() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = userAccountService.register(EMAIL, NAME, HASH, Role.VENUE).orElseThrow();

        assertThat(registered.getVerifiedAt()).isNull();
        assertThat(registered.isVerified()).isFalse();
    }

    @Test
    void register_stampsTheAccountCreationTime() {
        Instant before = Instant.now();
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = userAccountService.register(EMAIL, NAME, HASH, Role.VENUE).orElseThrow();

        assertThat(registered.getCreatedAt()).isBetween(before, Instant.now());
    }

    @Test
    void register_normalisesTheEmailBeforeCheckingAndSaving() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(userAccountService.register("  Owner@Example.COM  ", NAME, HASH, Role.VENUE))
                .isPresent();

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).existsByEmail(EMAIL);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
    }

    @Test
    void register_returnsEmptyForAnEmailThatIsAlreadyRegistered() {
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        User existing = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, createdAt);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

        assertThat(userAccountService.register(EMAIL, "Other Venue", "other-hash", Role.VENUE))
                .isEmpty();

        verify(userRepository, never()).save(any(User.class));
        User stored = userRepository.findByEmail(EMAIL).orElseThrow();
        assertThat(stored).isSameAs(existing);
        assertThat(stored.getEmail()).isEqualTo(EMAIL);
        assertThat(stored.getName()).isEqualTo(NAME);
        assertThat(stored.getPasswordHash()).isEqualTo(HASH);
        assertThat(stored.getRole()).isEqualTo(Role.VENUE);
        assertThat(stored.getCreatedAt()).isEqualTo(createdAt);
        assertThat(stored.isVerified()).isFalse();
    }

    @Test
    void register_returnsEmptyWhenAUniqueConstraintRejectsTheInsert() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        assertThat(userAccountService.register(EMAIL, NAME, HASH, Role.VENUE)).isEmpty();
    }

    @Test
    void register_rejectsAVenueAccountWithoutADisplayName() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);

        assertThatThrownBy(() -> userAccountService.register(EMAIL, " ", HASH, Role.VENUE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void findByEmail_matchesANormalisedEmail() {
        User account = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, Instant.now());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        Optional<User> found = userAccountService.findByEmail(" Owner@Example.com ");

        assertThat(found).contains(account);
    }

    @Test
    void findByEmail_isEmptyWhenNoAccountMatches() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThat(userAccountService.findByEmail(EMAIL)).isEmpty();
    }

    @Test
    void findById_returnsTheMatchingAccount() {
        User account = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, Instant.now());
        when(userRepository.findById(3L)).thenReturn(Optional.of(account));

        assertThat(userAccountService.findById(3L)).contains(account);
    }

    @Test
    void findById_isEmptyForAnUnknownId() {
        when(userRepository.findById(404L)).thenReturn(Optional.empty());

        assertThat(userAccountService.findById(404L)).isEmpty();
    }

    @Test
    void markVerified_stampsAndPersistsTheAccount() {
        User account = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, Instant.now());

        userAccountService.markVerified(account);

        assertThat(account.isVerified()).isTrue();
        assertThat(account.getVerifiedAt()).isNotNull();
        verify(userRepository).save(account);
    }

    @Test
    void markVerified_rejectsANullAccount() {
        assertThatThrownBy(() -> userAccountService.markVerified(null))
                .isInstanceOf(NullPointerException.class);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void authenticate_returnsTheAccountWhenThePasswordMatches() {
        User account = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, Instant.now());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches(RAW_PASSWORD, HASH)).thenReturn(true);

        assertThat(userAccountService.authenticate(EMAIL, RAW_PASSWORD)).contains(account);
    }

    @Test
    void authenticate_isEmptyWhenThePasswordIsWrong() {
        User account = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, Instant.now());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong-password", HASH)).thenReturn(false);

        assertThat(userAccountService.authenticate(EMAIL, "wrong-password")).isEmpty();
    }

    @Test
    void authenticate_isEmptyForAnUnknownEmail() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.matches(eq(RAW_PASSWORD), anyString())).thenReturn(false);

        assertThat(userAccountService.authenticate(EMAIL, RAW_PASSWORD)).isEmpty();
    }

    @Test
    void authenticate_stillComparesAHashForAnUnknownEmail() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.matches(eq(RAW_PASSWORD), anyString())).thenReturn(false);

        userAccountService.authenticate(EMAIL, RAW_PASSWORD);

        verify(passwordEncoder).matches(eq(RAW_PASSWORD), anyString());
    }

    @Test
    void authenticate_normalisesTheEmailBeforeLookup() {
        User account = User.createAccount(EMAIL, NAME, HASH, Role.VENUE, Instant.now());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches(RAW_PASSWORD, HASH)).thenReturn(true);

        assertThat(userAccountService.authenticate(" Owner@Example.COM ", RAW_PASSWORD)).contains(account);
    }

    @Test
    void authenticate_rejectsANullEmail() {
        assertThatThrownBy(() -> userAccountService.authenticate(null, RAW_PASSWORD))
                .isInstanceOf(NullPointerException.class);
        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void authenticate_rejectsANullPassword() {
        assertThatThrownBy(() -> userAccountService.authenticate(EMAIL, null))
                .isInstanceOf(NullPointerException.class);
        verifyNoInteractions(userRepository, passwordEncoder);
    }
}
