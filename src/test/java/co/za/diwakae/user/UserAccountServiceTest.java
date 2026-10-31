package co.za.diwakae.user;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.exception.ConflictException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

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
        userAccountService = new UserAccountService(userRepository, passwordEncoder);
    }

    @Test
    void register_savesAVenueAccount() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = userAccountService.register(EMAIL, NAME, HASH, Role.VENUE);

        assertThat(registered.getEmail()).isEqualTo(EMAIL);
        assertThat(registered.getName()).isEqualTo(NAME);
        assertThat(registered.getPasswordHash()).isEqualTo(HASH);
        assertThat(registered.getRole()).isEqualTo(Role.VENUE);
    }

    @Test
    void register_startsTheAccountUnverified() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = userAccountService.register(EMAIL, NAME, HASH, Role.VENUE);

        assertThat(registered.getVerifiedAt()).isNull();
        assertThat(registered.isVerified()).isFalse();
    }

    @Test
    void register_stampsTheAccountCreationTime() {
        Instant before = Instant.now();
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User registered = userAccountService.register(EMAIL, NAME, HASH, Role.VENUE);

        assertThat(registered.getCreatedAt()).isBetween(before, Instant.now());
    }

    @Test
    void register_normalisesTheEmailBeforeCheckingAndSaving() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        userAccountService.register("  Owner@Example.COM  ", NAME, HASH, Role.VENUE);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).existsByEmail(EMAIL);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
    }

    @Test
    void register_rejectsAnEmailThatIsAlreadyRegistered() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> userAccountService.register(EMAIL, NAME, HASH, Role.VENUE))
                .isInstanceOf(ConflictException.class)
                .hasMessage(ErrorMessages.EMAIL_ALREADY_REGISTERED);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void register_translatesAUniqueConstraintRaceIntoAConflict() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        assertThatThrownBy(() -> userAccountService.register(EMAIL, NAME, HASH, Role.VENUE))
                .isInstanceOf(ConflictException.class)
                .hasMessage(ErrorMessages.EMAIL_ALREADY_REGISTERED)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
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
