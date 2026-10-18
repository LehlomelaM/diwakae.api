package co.za.diwakae.auth;

import com.jayway.jsonpath.JsonPath;

import co.za.diwakae.event.EventRepository;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.requestFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ExtendWith(RestDocumentationExtension.class)
class AuthControllerIntegrationTest {

    private static final FieldDescriptor[] TOKEN_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("token").description("Signed JWT for the authenticated account")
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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;

    private static final String EMAIL = "venue@example.com";
    private static final String PASSWORD = "secret123";
    private static final String REGISTER_PASSWORD = "Secret123!";

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        eventRepository.deleteAll();
        userRepository.deleteAll();
        userRepository.save(User.builder()
                .email(EMAIL)
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .build());

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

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
        assertThat(jwtService.extractEmail(token)).isEqualTo(EMAIL);
        assertThat(jwtService.extractRole(token)).isEqualTo(Role.VENUE.name());
        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(saved.getId(), EMAIL, Role.VENUE));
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

    @Test
    void register_createsUserAndReturnsToken() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Secret123!\",\"role\":\"USER\",\"name\":\"New User\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andDo(document("auth-register-success",
                        requestFields(
                                fieldWithPath("email").description("Email address for the new account; trimmed and lowercased before storage, at most 255 characters"),
                                fieldWithPath("password").description("8-64 characters with uppercase, lowercase, digit, and special character"),
                                fieldWithPath("role").description("Either `VENUE` or `USER`"),
                                fieldWithPath("name").description("Display name, at most 255 characters; required for `VENUE` accounts, optional for `USER` accounts").optional()),
                        responseFields(TOKEN_RESPONSE)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String token = JsonPath.read(body, "$.token");
        assertThat(jwtService.extractEmail(token)).isEqualTo("new@example.com");
        assertThat(jwtService.extractRole(token)).isEqualTo(Role.USER.name());

        User registered = userRepository.findByEmail("new@example.com").orElseThrow();
        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(registered.getId(), "new@example.com", Role.USER));
        assertThat(registered.getRole()).isEqualTo(Role.USER);
        assertThat(registered.getName()).isEqualTo("New User");
        assertThat(passwordEncoder.matches("Secret123!", registered.getPasswordHash())).isTrue();
    }

    @Test
    void register_allowsUserWithoutName() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"plainuser@example.com\",\"password\":\"Secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        User registered = userRepository.findByEmail("plainuser@example.com").orElseThrow();
        assertThat(registered.getRole()).isEqualTo(Role.USER);
        assertThat(registered.getName()).isNull();
    }

    @Test
    void register_returns400ForVenueWithoutName() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"newvenue@example.com\",\"password\":\"Secret123!\",\"role\":\"VENUE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));

        assertThat(userRepository.findByEmail("newvenue@example.com")).isEmpty();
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
    void register_returns409ForDuplicateEmail() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"venue@example.com\",\"password\":\"Secret123!\",\"role\":\"VENUE\",\"name\":\"The Venue\"}"))
                .andExpect(status().isConflict())
                .andDo(document("auth-register-duplicate", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void register_normalizesEmailSoLoginIsCaseInsensitive() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Bob@Example.com\",\"password\":\"Secret123!\",\"role\":\"USER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        assertThat(userRepository.findByEmail("bob@example.com")).isPresent();
        assertThat(userRepository.findByEmail("Bob@Example.com")).isEmpty();

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@example.com\",\"password\":\"Secret123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void login_normalizesEmailForSeededUser() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Venue@Example.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void register_returns409ForDuplicateEmailWithDifferentCase() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"VENUE@EXAMPLE.COM\",\"password\":\"Secret123!\",\"role\":\"VENUE\",\"name\":\"The Venue\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Email already registered"));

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
}