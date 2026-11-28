package co.za.diwakae.auth;

import co.za.diwakae.event.EventRepository;
import co.za.diwakae.mail.MailService;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the abuse policies actually refuse. The limits are lowered through properties so the test
 * reaches the boundary in a few requests; every other auth test raises them instead.
 */
@SpringBootTest(properties = {
        "app.auth.rate-limit.login.ip.max-requests=3",
        "app.auth.rate-limit.login.ip.window-seconds=60",
        "app.auth.rate-limit.login.email.max-requests=1000",
        "app.auth.rate-limit.register.ip.max-requests=2",
        "app.auth.rate-limit.register.ip.window-seconds=60",
        "app.auth.rate-limit.resend.ip.max-requests=1000",
        "app.auth.rate-limit.resend.email.max-requests=1000",
        "app.auth.rate-limit.resend.email-gap.max-requests=1",
        "app.auth.rate-limit.resend.email-gap.window-seconds=600"
})
@ActiveProfiles("dev")
@ExtendWith(RestDocumentationExtension.class)
class AuthRateLimitIntegrationTest {

    private static final String LOGIN_IP = "203.0.113.50";
    private static final String REGISTER_IP = "203.0.113.52";
    private static final String RESEND_IP = "203.0.113.51";
    private static final String PASSWORD = "secret123";
    private static final String REGISTER_PASSWORD = "Secret123!";
    private static final String SIGN_IN_LIMIT_MESSAGE = "Too many sign-in attempts; try again later";
    private static final String SIGN_UP_LIMIT_MESSAGE = "Too many sign-up attempts; try again later";
    private static final String RESEND_LIMIT_MESSAGE =
            "Too many verification email requests; try again later";

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; never names the address or the limit")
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

    @MockitoBean
    private MailService mailService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        tokenRepository.deleteAll();
        eventRepository.deleteAll();
        userRepository.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    @Test
    void login_refusesFurtherAttemptsFromOneIpOnceItsWindowIsUsed() throws Exception {
        userRepository.save(User.builder()
                .email("venue@example.com")
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(Role.VENUE)
                .createdAt(Instant.now())
                .verifiedAt(Instant.now())
                .build());

        for (int attempt = 0; attempt < 3; attempt++) {
            loginFrom(LOGIN_IP, "{\"email\":\"venue@example.com\",\"password\":\"wrong\"}")
                    .andExpect(status().isUnauthorized());
        }

        loginFrom(LOGIN_IP, "{\"email\":\"venue@example.com\",\"password\":\"wrong\"}")
                .andExpect(status().is(429))
                .andExpect(jsonPath("$.message").value(SIGN_IN_LIMIT_MESSAGE))
                .andDo(document("auth-login-rate-limited", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void register_refusesFurtherAttemptsFromOneIpOnceItsWindowIsUsed() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            registerFrom(REGISTER_IP, "signup" + attempt + "@example.com")
                    .andExpect(status().isCreated());
        }

        registerFrom(REGISTER_IP, "signup-blocked@example.com")
                .andExpect(status().is(429))
                .andExpect(jsonPath("$.message").value(SIGN_UP_LIMIT_MESSAGE))
                .andDo(document("auth-register-rate-limited", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void resend_refusesASecondRequestForTheSameAddressInsideTheMinimumGap() throws Exception {
        userRepository.save(User.builder()
                .email("resend@example.com")
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role(Role.USER)
                .createdAt(Instant.now())
                .build());

        mockMvc.perform(post("/api/auth/resend")
                        .with(remoteAddr(RESEND_IP))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"resend@example.com\"}"))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/auth/resend")
                        .with(remoteAddr(RESEND_IP))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"resend@example.com\"}"))
                .andExpect(status().is(429))
                .andExpect(jsonPath("$.message").value(RESEND_LIMIT_MESSAGE))
                .andDo(document("auth-resend-rate-limited", responseFields(ERROR_RESPONSE)));

        verify(mailService, times(1))
                .sendVerificationEmail(eq("resend@example.com"), anyString(), any(Instant.class));
    }

    private ResultActions loginFrom(String ip, String body) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .with(remoteAddr(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions registerFrom(String ip, String email) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .with(remoteAddr(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + REGISTER_PASSWORD
                        + "\",\"role\":\"USER\"}"));
    }

    private static RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
