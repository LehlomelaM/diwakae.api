package co.za.diwakae.auth;

import com.jayway.jsonpath.JsonPath;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.event.EventRepository;
import co.za.diwakae.mail.MailService;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserAccountService;
import co.za.diwakae.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.requestFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The auth HTTP contract. Limit properties are raised here so unrelated scenarios do not trip the
 * shared per-IP buckets; the real policies are exercised in {@link AuthRateLimitIntegrationTest}.
 */
@SpringBootTest(properties = {
        "app.auth.rate-limit.login.ip.max-requests=10000",
        "app.auth.rate-limit.login.email.max-requests=10000",
        "app.auth.rate-limit.register.ip.max-requests=10000",
        "app.auth.rate-limit.resend.ip.max-requests=10000",
        "app.auth.rate-limit.resend.email.max-requests=10000",
        "app.auth.rate-limit.resend.email-gap.max-requests=10000"
})
@ActiveProfiles("dev")
@ExtendWith(RestDocumentationExtension.class)
class AuthControllerIntegrationTest {

    private static final String BASE_URL = "http://localhost:5173";
    private static final String CHECK_EMAIL_MESSAGE = "Check your email to verify your account";
    private static final String INVALID_TOKEN_MESSAGE = "Invalid or expired verification token";

    private static final FieldDescriptor[] TOKEN_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("token").description("Signed JWT for the authenticated account")
    };

    private static final FieldDescriptor[] MESSAGE_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("message").description("Confirmation text")
    };

    private static final FieldDescriptor[] DUPLICATE_MESSAGE_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("message").description("Same confirmation text as a genuinely new registration; the response never reveals that the address already exists")
    };

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; validation errors join each field as `field: message`")
    };

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EmailVerificationTokenRepository tokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserAccountService accountService;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private MailService mailService;

    private MockMvc mockMvc;

    private static final String EMAIL = "venue@example.com";
    private static final String PASSWORD = "secret123";
    private static final String REGISTER_PASSWORD = "Secret123!";

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        tokenRepository.deleteAll();
        eventRepository.deleteAll();
        userRepository.deleteAll();
        userRepository.save(User.builder()
                .email(EMAIL)
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .verifiedAt(Instant.now())
                .build());

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    // ########### LOGIN ##########################

    @Test
    void login_returnsTokenWithRoleForValidCredentials() throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"venue@example.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andDo(document("auth-login-success",
                        requestFields(
                                fieldWithPath("email").description("Registered email address; trimmed and lowercased before lookup, so login is case-insensitive"),
                                fieldWithPath("password").description("Account password")),
                        responseFields(TOKEN_RESPONSE)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String token = JsonPath.read(body, "$.token");

        User saved = userRepository.findByEmail(EMAIL).orElseThrow();
        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(saved.getId(), EMAIL, Role.VENUE));
    }

    @Test
    void login_returns403ForCorrectPasswordOnUnverifiedAccount() throws Exception {
        saveUnverifiedUser("unverified@example.com");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"unverified@example.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ErrorMessages.EMAIL_NOT_VERIFIED))
                .andDo(document("auth-login-unverified", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void login_returns401ForWrongPasswordOnUnverifiedAccount() throws Exception {
        saveUnverifiedUser("unverified@example.com");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"unverified@example.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_returns401ForWrongPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"venue@example.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andDo(document("auth-login-invalid", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void login_returns401ForUnknownEmail() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isUnauthorized());
    }

    // ########### REGISTER ##########################

    @Test
    void register_returns201WithMessageAndNoTokenAndCreatesUnverifiedUser() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Secret123!\",\"role\":\"USER\",\"name\":\"New User\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andDo(document("auth-register-success",
                        requestFields(
                                fieldWithPath("email").description("Email address for the new account; trimmed and lowercased before storage, at most 255 characters"),
                                fieldWithPath("password").description("8-64 characters with uppercase, lowercase, digit, and special character"),
                                fieldWithPath("role").description("Either `VENUE` or `USER`"),
                                fieldWithPath("name").description("Display name, at most 255 characters; required for `VENUE` accounts, optional for `USER` accounts").optional()),
                        responseFields(MESSAGE_RESPONSE)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<String>read(body, "$.message")).isEqualTo(CHECK_EMAIL_MESSAGE);

        User registered = userRepository.findByEmail("new@example.com").orElseThrow();
        assertThat(registered.getRole()).isEqualTo(Role.USER);
        assertThat(registered.getName()).isEqualTo("New User");
        assertThat(registered.isVerified()).isFalse();
        assertThat(registered.getVerifiedAt()).isNull();
        // The account seam compares through BCrypt, so a match proves the raw password was hashed
        // on the way in, without reading the stored hash out of the entity.
        assertThat(accountService.authenticate("new@example.com", "Secret123!")).isPresent();

        String rawToken = captureSingleVerificationToken("new@example.com");
        EmailVerificationToken stored = tokenRepository.findByTokenHash(sha256Hex(rawToken)).orElseThrow();
        assertThat(stored.getUserId()).isEqualTo(registered.getId());
        assertThat(stored.isUsed()).isFalse();
        assertThat(stored.getUsedAt()).isNull();
        assertThat(stored.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofHours(23)));
    }

    @Test
    void register_allowsUserWithoutName() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"plainuser@example.com\",\"password\":\"Secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE));

        User registered = userRepository.findByEmail("plainuser@example.com").orElseThrow();
        assertThat(registered.getRole()).isEqualTo(Role.USER);
        assertThat(registered.getName()).isNull();
        assertThat(registered.isVerified()).isFalse();
    }

    @Test
    void register_returns400ForVenueWithoutName() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"newvenue@example.com\",\"password\":\"Secret123!\",\"role\":\"VENUE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));

        assertThat(userRepository.findByEmail("newvenue@example.com")).isEmpty();
        verifyNoInteractions(mailService);
    }

    @Test
    void register_returns400ForVenueWithBlankName() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"blankvenue@example.com\",\"password\":\"Secret123!\",\"role\":\"VENUE\",\"name\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));

        assertThat(userRepository.findByEmail("blankvenue@example.com")).isEmpty();
    }

    @Test
    void register_returns201WithTheSameMessageForAnAlreadyRegisteredEmailAndSendsNoMail() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"venue@example.com\",\"password\":\"Secret123!\",\"role\":\"VENUE\",\"name\":\"The Venue\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andDo(document("auth-register-duplicate", responseFields(DUPLICATE_MESSAGE_RESPONSE)));

        verifyNoInteractions(mailService);
        assertThat(tokenRepository.count()).isZero();
    }

    @Test
    void register_normalizesEmailBeforeStorage() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Bob@Example.com\",\"password\":\"Secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isCreated());

        assertThat(userRepository.findByEmail("bob@example.com")).isPresent();
        assertThat(userRepository.findByEmail("Bob@Example.com")).isEmpty();
    }

    @Test
    void register_returns201ForDuplicateEmailWithDifferentCaseAndSendsNoMail() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"VENUE@EXAMPLE.COM\",\"password\":\"Secret123!\",\"role\":\"VENUE\",\"name\":\"The Venue\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE));

        verifyNoInteractions(mailService);
        assertThat(tokenRepository.count()).isZero();
        assertThat(userRepository.findByEmail("VENUE@EXAMPLE.COM")).isEmpty();
    }

    @Test
    void register_returns400ForEmailLongerThan255Characters() throws Exception {
        String longEmail = "a".repeat(245) + "@example.com";

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + longEmail + "\",\"password\":\"Secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("email")));

        assertThat(userRepository.findByEmail(longEmail)).isEmpty();
    }

    @Test
    void register_returns400ForNameLongerThan255Characters() throws Exception {
        String longName = "n".repeat(256);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"longname@example.com\",\"password\":\"Secret123!\",\"role\":\"USER\",\"name\":\"" + longName + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));
    }

    @Test
    void register_returns400ForInvalidEmail() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"Secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("email")))
                .andDo(document("auth-register-validation", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void register_returns400ForBlankPassword() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("password")));
    }

    @Test
    void register_returns400ForShortPassword() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Short1!\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("password")));
    }

    @Test
    void register_returns400ForPasswordWithoutUppercase() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("password")));
    }

    @Test
    void register_returns400ForPasswordWithoutDigit() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"SecretPass!\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("password")));
    }

    @Test
    void register_returns400ForPasswordWithoutSpecialCharacter() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Secret123\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("password")));
    }

    @Test
    void register_acceptsAFullLengthAsciiPasswordWithinTheByteLimit() throws Exception {
        String password = "Aa1!" + "a".repeat(60);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"long-ascii@example.com\",\"password\":\"" + password + "\",\"role\":\"USER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE));

        assertThat(userRepository.findByEmail("long-ascii@example.com")).isPresent();
    }

    @Test
    void register_returns400ForAShortPasswordOverTheByteLimit() throws Exception {
        // 54 characters, but each accented letter is two bytes, so this is 104 bytes.
        String password = "Aa1!" + "\u00e9".repeat(50);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"multi-byte@example.com\",\"password\":\"" + password + "\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("72 bytes")));

        assertThat(userRepository.findByEmail("multi-byte@example.com")).isEmpty();
    }

    @Test
    void register_returns400ForMissingRole() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Secret123!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("role")));
    }

    @Test
    void register_returns400ForInvalidRole() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Secret123!\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest());
    }

    // ########### VERIFY ##########################

    @Test
    void verify_returnsTokenMarksUserVerifiedAndBurnsTheToken() throws Exception {
        registerUser("verify@example.com");
        String rawToken = captureSingleVerificationToken("verify@example.com");

        String body = mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andDo(document("auth-verify-success",
                        requestFields(fieldWithPath("token").description("Raw token from the verification link")),
                        responseFields(TOKEN_RESPONSE)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String jwt = JsonPath.read(body, "$.token");

        User user = userRepository.findByEmail("verify@example.com").orElseThrow();
        assertThat(jwtService.parse(jwt))
                .contains(new AuthenticatedUser(user.getId(), "verify@example.com", Role.USER));
        assertThat(user.isVerified()).isTrue();
        assertThat(user.getVerifiedAt()).isNotNull();

        EmailVerificationToken burned = tokenRepository.findByTokenHash(sha256Hex(rawToken)).orElseThrow();
        assertThat(burned.isUsed()).isTrue();
        assertThat(burned.getUsedAt()).isNotNull();
    }

    @Test
    void verify_rejectsReplayedToken() throws Exception {
        registerUser("replay@example.com");
        String rawToken = captureSingleVerificationToken("replay@example.com");

        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(INVALID_TOKEN_MESSAGE))
                .andDo(document("auth-verify-invalid", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void verify_rejectsUnknownToken() throws Exception {
        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"unknown-token\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(INVALID_TOKEN_MESSAGE));
    }

    @Test
    void verify_rejectsExpiredToken() throws Exception {
        User user = saveUnverifiedUser("expired@example.com");
        String rawToken = storeToken(user, Instant.now().minusSeconds(60), null);

        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(INVALID_TOKEN_MESSAGE));

        assertThat(userRepository.findByEmail("expired@example.com").orElseThrow().isVerified()).isFalse();
    }

    @Test
    void verify_rejectsUsedToken() throws Exception {
        User user = saveUnverifiedUser("used@example.com");
        String rawToken = storeToken(user, Instant.now().plus(Duration.ofHours(1)), Instant.now().minusSeconds(30));

        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(INVALID_TOKEN_MESSAGE));

        assertThat(userRepository.findByEmail("used@example.com").orElseThrow().isVerified()).isFalse();
    }

    @Test
    void verify_rejectsSupersededTokenAndAcceptsTheNewest() throws Exception {
        registerUser("superseded@example.com");

        mockMvc.perform(post("/api/auth/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"superseded@example.com\"}"))
                .andExpect(status().isAccepted());

        ArgumentCaptor<String> links = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(2))
                .sendVerificationEmail(eq("superseded@example.com"), links.capture(), any(Instant.class));
        String supersededToken = tokenFromLink(links.getAllValues().get(0));
        String newestToken = tokenFromLink(links.getAllValues().get(1));

        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + supersededToken + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(INVALID_TOKEN_MESSAGE));

        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + newestToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void verify_returns400ForBlankToken() throws Exception {
        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("token")));
    }

    // ########### RESEND ##########################

    @Test
    void resend_returns202ForUnknownEmailAndDoesNotLeakExistence() throws Exception {
        String unknownBody = mockMvc.perform(post("/api/auth/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE))
                .andReturn()
                .getResponse()
                .getContentAsString();

        verifyNoInteractions(mailService);

        saveUnverifiedUser("known@example.com");
        String knownBody = mockMvc.perform(post("/api/auth/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"known@example.com\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE))
                .andDo(document("auth-resend-success",
                        requestFields(fieldWithPath("email").description("Address to resend the verification link to; never reveals whether the account exists")),
                        responseFields(MESSAGE_RESPONSE)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(unknownBody).isEqualTo(knownBody);
        verify(mailService).sendVerificationEmail(eq("known@example.com"), any(), any(Instant.class));
    }

    @Test
    void resend_doesNotSendToVerifiedAccountAndSaysNothing() throws Exception {
        mockMvc.perform(post("/api/auth/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"venue@example.com\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(CHECK_EMAIL_MESSAGE));

        verifyNoInteractions(mailService);
        assertThat(tokenRepository.count()).isZero();
    }

    @Test
    void resend_supersedesTheOlderToken() throws Exception {
        registerUser("resend@example.com");
        String firstToken = captureSingleVerificationToken("resend@example.com");

        mockMvc.perform(post("/api/auth/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"resend@example.com\"}"))
                .andExpect(status().isAccepted());

        ArgumentCaptor<String> links = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(2)).sendVerificationEmail(eq("resend@example.com"), links.capture(), any(Instant.class));
        String secondToken = tokenFromLink(links.getAllValues().get(1));

        EmailVerificationToken first = tokenRepository.findByTokenHash(sha256Hex(firstToken)).orElseThrow();
        EmailVerificationToken second = tokenRepository.findByTokenHash(sha256Hex(secondToken)).orElseThrow();
        assertThat(first.isUsed()).isTrue();
        assertThat(second.isUsed()).isFalse();
        assertThat(tokenRepository.count()).isEqualTo(2);
    }

    @Test
    void resend_returns400ForInvalidEmail() throws Exception {
        mockMvc.perform(post("/api/auth/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("email")));
    }

    @Test
    void login_returns400ForInvalidEmail() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"secret123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("email")));
    }

    @Test
    void login_returns400ForBlankPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"venue@example.com\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("password")));
    }

    private void registerUser(String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + REGISTER_PASSWORD + "\",\"role\":\"USER\"}"))
                .andExpect(status().isCreated());
    }

    private String captureSingleVerificationToken(String email) {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendVerificationEmail(eq(email), link.capture(), any(Instant.class));
        return tokenFromLink(link.getValue());
    }

    private static String tokenFromLink(String link) {
        String prefix = BASE_URL + "/verify-email?token=";
        assertThat(link).startsWith(prefix);
        return link.substring(prefix.length());
    }

    private User saveUnverifiedUser(String email) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(Role.USER)
                .createdAt(Instant.now())
                .build());
    }

    private String storeToken(User user, Instant expiresAt, Instant usedAt) {
        String rawToken = UUID.randomUUID().toString();
        EmailVerificationToken token = new EmailVerificationToken(
                user.getId(), sha256Hex(rawToken), expiresAt, Instant.now());
        if (usedAt != null) {
            token.markUsed(usedAt);
        }
        tokenRepository.save(token);
        return rawToken;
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
