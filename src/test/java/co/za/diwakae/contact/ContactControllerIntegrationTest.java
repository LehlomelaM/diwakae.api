package co.za.diwakae.contact;

import co.za.diwakae.mail.DeliveryOutcome;
import co.za.diwakae.mail.MailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.requestFields;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP contract for the public contact form. Every request is sent without a token on purpose: the
 * endpoint must stay public.
 *
 * <p>The rate limit is raised for the whole class so the many validation requests do not exhaust one
 * shared bucket; the limiter itself is covered by {@link ContactRateLimiterTest}.</p>
 */
@ActiveProfiles("dev")
@SpringBootTest
@ExtendWith(RestDocumentationExtension.class)
class ContactControllerIntegrationTest {

    private static final String VALID_BODY = """
            {"category":"QUERY","name":"Nomsa Mokoena",
             "email":"nomsa@example.com",
             "message":"I would like to ask about listing a venue."}""";

    private static final int RATE_LIMIT_MAX_REQUESTS = 1000;

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail")
    };

    @DynamicPropertySource
    static void contactProperties(DynamicPropertyRegistry registry) {
        registry.add("app.contact.rate-limit.max-requests",
                () -> Integer.toString(RATE_LIMIT_MAX_REQUESTS));
        registry.add("app.contact.rate-limit.window-seconds", () -> "3600");
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ContactMessageRepository contactMessageRepository;

    @Autowired
    private ContactRateLimiter rateLimiter;

    @MockitoSpyBean
    private MailService mailService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        contactMessageRepository.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    @Test
    void submit_withoutAToken_storesTheMessageAndReturns201() throws Exception {
        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message")
                        .value("Thank you. Your message has been received."))
                .andDo(document("contact-create",
                        requestFields(
                                fieldWithPath("category").description(
                                        "One of `COMPLAINT`, `IMPROVEMENT`, `QUERY`, `SITE_PROBLEM`, "
                                                + "`CONTENT_REPORT`, `ACCOUNT_HELP`, `VENUE_PARTNERSHIP`"),
                                fieldWithPath("name").description("Sender name, at most 255 characters"),
                                fieldWithPath("email").description("Sender email, well formed and at most 255 characters"),
                                fieldWithPath("message").description("Message body, at most 5000 characters")),
                        responseFields(
                                fieldWithPath("message").description(
                                        "Fixed acknowledgement; the stored message is never echoed back"))));

        List<ContactMessage> stored = contactMessageRepository.findAll();
        assertThat(stored).hasSize(1);
        ContactMessage message = stored.getFirst();
        assertThat(message.getCategory()).isEqualTo(ContactCategory.QUERY);
        assertThat(message.getStatus()).isEqualTo(ContactStatus.NEW);
        assertThat(message.getUserId()).isNull();
        assertThat(message.getCreatedAt()).isNotNull();
    }

    @ParameterizedTest
    @EnumSource(ContactCategory.class)
    void submit_acceptsEveryDocumentedCategory(ContactCategory category) throws Exception {
        String body = """
                {"category":"%s","name":"Nomsa","email":"nomsa@example.com",
                 "message":"A message for this category."}""".formatted(category.name());

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        assertThat(contactMessageRepository.findAll())
                .singleElement()
                .extracting(ContactMessage::getCategory)
                .isEqualTo(category);
    }

    @Test
    void submit_rejectsAnUnknownCategoryWith400AndAFieldMessage() throws Exception {
        String body = """
                {"category":"NOT_A_CATEGORY","name":"Nomsa","email":"nomsa@example.com",
                 "message":"A message."}""";

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("category")))
                .andDo(document("contact-invalid-category", responseFields(ERROR_RESPONSE)));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_rejectsABlankNameWith400() throws Exception {
        String body = """
                {"category":"QUERY","name":"   ","email":"nomsa@example.com",
                 "message":"A message."}""";

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_rejectsAMalformedEmailWith400() throws Exception {
        String body = """
                {"category":"QUERY","name":"Nomsa","email":"not-an-email",
                 "message":"A message."}""";

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("email")));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_rejectsAMissingMessageWith400() throws Exception {
        String body = """
                {"category":"QUERY","name":"Nomsa","email":"nomsa@example.com"}""";

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("message")));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_rejectsAMessageOverTheFieldLimitWith400() throws Exception {
        String body = """
                {"category":"QUERY","name":"Nomsa","email":"nomsa@example.com",
                 "message":"%s"}""".formatted("x".repeat(5001));

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("message")));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_rejectsAnOversizedBodyBeforeReadingItWith413() throws Exception {
        String body = """
                {"category":"QUERY","name":"Nomsa","email":"nomsa@example.com",
                 "message":"%s"}""".formatted("x".repeat(20_000));

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isContentTooLarge())
                .andDo(document("contact-body-too-large", responseFields(ERROR_RESPONSE)));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_rejectsARequestOverThePerIpRateLimitWith429() throws Exception {
        String clientIp = "198.51.100.23";
        for (int attempt = 0; attempt < RATE_LIMIT_MAX_REQUESTS; attempt++) {
            assertThat(rateLimiter.tryAcquire(clientIp)).isTrue();
        }

        mockMvc.perform(post("/api/contact")
                        .with(request -> {
                            request.setRemoteAddr(clientIp);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message")
                        .value(containsString("Too many contact submissions")))
                .andDo(document("contact-rate-limited", responseFields(ERROR_RESPONSE)));

        assertThat(contactMessageRepository.count()).isZero();
    }

    @Test
    void submit_stillReturns201WhenTheSiteNotificationCannotBePrepared() throws Exception {
        doReturn(DeliveryOutcome.FAILED)
                .when(mailService).sendSiteNotification(anyString(), anyString());

        mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message")
                        .value("Thank you. Your message has been received."));

        assertThat(contactMessageRepository.count()).isEqualTo(1);
    }
}
