package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.restdocs.RestDocumentationContextProvider;
import org.springframework.restdocs.RestDocumentationExtension;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;
import static org.springframework.restdocs.payload.PayloadDocumentation.responseFields;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(RestDocumentationExtension.class)
class GlobalExceptionHandlerTest {

    private static final FieldDescriptor[] ERROR_RESPONSE = new FieldDescriptor[] {
            fieldWithPath("timestamp").description("ISO 8601 instant the error occurred"),
            fieldWithPath("status").description("HTTP status code"),
            fieldWithPath("error").description("HTTP reason phrase"),
            fieldWithPath("message").description("Human-readable detail; validation errors join each field as `field: message`")
    };

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-10-31T08:15:30Z"), ZoneOffset.UTC);

    private MockMvc mockMvc;

    @BeforeEach
    void setUp(RestDocumentationContextProvider restDocumentation) {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler(
                        new ErrorResponseFactory(FIXED_CLOCK),
                        new ValidationErrorFormatter()))
                .apply(documentationConfiguration(restDocumentation))
                .build();
    }

    @Test
    void validationError_mapsTo400WithFieldMessages() throws Exception {
        mockMvc.perform(post("/test/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("name:")));
    }

    @Test
    void malformedBody_mapsTo400() throws Exception {
        mockMvc.perform(post("/test/malformed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.MALFORMED_REQUEST_BODY));
    }

    @Test
    void malformedBodyCausedByAPayloadTooLarge_mapsTo413() throws Exception {
        mockMvc.perform(post("/test/wrapped-payload-too-large"))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value("Content Too Large"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.PAYLOAD_TOO_LARGE));
    }

    @Test
    void badCredentials_mapsTo401() throws Exception {
        mockMvc.perform(post("/test/bad-credentials"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.INVALID_CREDENTIALS));
    }

    @Test
    void emailNotVerified_mapsTo403WithSafeMessage() throws Exception {
        mockMvc.perform(post("/test/email-not-verified"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.EMAIL_NOT_VERIFIED))
                .andDo(document("errors-email-not-verified", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void resourceNotFound_mapsTo404WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/resource-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.RESOURCE_NOT_FOUND));
    }

    @Test
    void forbiddenAction_mapsTo403WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/forbidden-action"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.FORBIDDEN_ACTION));
    }

    @Test
    void conflict_mapsTo409WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.CONFLICT));
    }

    @Test
    void invalidRequest_mapsTo400WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/invalid-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.INVALID_REQUEST));
    }

    @Test
    void rateLimitExceeded_mapsTo429WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/rate-limit-exceeded"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.RATE_LIMIT_EXCEEDED));
    }

    @Test
    void payloadTooLarge_mapsTo413WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/payload-too-large"))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value("Content Too Large"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.PAYLOAD_TOO_LARGE));
    }

    @Test
    void unsupportedMediaTypeDomain_mapsTo415WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/unsupported-media-type-domain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void authenticationRequired_mapsTo401WithDefaultMessage() throws Exception {
        mockMvc.perform(post("/test/authentication-required"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.AUTHENTICATION_REQUIRED));
    }

    @Test
    void storageException_mapsTo500WithGenericBodyAndDoesNotLeakInternalDetail() throws Exception {
        mockMvc.perform(post("/test/storage-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.INTERNAL_SERVER_ERROR))
                .andExpect(content().string(not(containsString("/var/data"))))
                .andExpect(content().string(not(containsString("secret-key"))));
    }

    @Test
    void subclassOfBaseException_isMappedByBaseHandlerWithItsOwnMessage() throws Exception {
        mockMvc.perform(post("/test/domain-subclass"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Widget 7 not found"));
    }

    @Test
    void malformedPathVariable_mapsTo400WithoutEchoingTheValue() throws Exception {
        mockMvc.perform(get("/test/events/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("eventId: " + ErrorMessages.INVALID_PARAMETER_VALUE))
                .andExpect(content().string(not(containsString("not-a-number"))));
    }

    @Test
    void patchValidationError_keepsFieldErrorShape() throws Exception {
        mockMvc.perform(patch("/test/venue-profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\" \",\"phone\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("venueName: must not be blank")))
                .andExpect(jsonPath("$.message").value(containsString("phone: must be a valid phone number")));
    }

    @Test
    void contactRequestWithMissingCategory_keepsFieldErrorShape() throws Exception {
        mockMvc.perform(post("/test/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A Client\",\"email\":\"client@example.com\",\"message\":\"Hi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("category: must be one of the allowed categories")));
    }

    @Test
    void contactRequestWithUnknownCategory_mapsTo400StandardShape() throws Exception {
        mockMvc.perform(post("/test/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"NOT_A_CATEGORY\",\"name\":\"A Client\","
                                + "\"email\":\"client@example.com\",\"message\":\"Hi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.MALFORMED_REQUEST_BODY));
    }

    @Test
    void contactRequestWithOverlongMessage_keepsFieldErrorShape() throws Exception {
        String overlongMessage = "x".repeat(2001);
        mockMvc.perform(post("/test/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"QUERY","name":"A Client","email":"client@example.com","message":"%s"}
                                """.formatted(overlongMessage)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value(containsString("message: must be at most 2000 characters")));
    }

    @Test
    void maxUploadSizeExceeded_mapsTo413() throws Exception {
        mockMvc.perform(post("/test/max-upload-size"))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value("Content Too Large"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.UPLOAD_TOO_LARGE));
    }

    @Test
    void unsupportedMediaType_mapsTo415() throws Exception {
        mockMvc.perform(post("/test/unsupported-media-type"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void methodNotSupported_mapsTo405WithoutLeakingMessage() throws Exception {
        mockMvc.perform(post("/test/method-not-supported"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error").value("Method Not Allowed"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.METHOD_NOT_ALLOWED))
                .andExpect(content().string(not(containsString("sensitive internal detail"))))
                .andDo(document("errors-method-not-allowed", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void wrongHttpMethodOnExistingRoute_mapsTo405Not500() throws Exception {
        mockMvc.perform(get("/test/validation"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error").value("Method Not Allowed"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.METHOD_NOT_ALLOWED));
    }

    @Test
    void mediaTypeNotAcceptable_mapsTo406WithoutLeakingMessage() throws Exception {
        mockMvc.perform(post("/test/not-acceptable"))
                .andExpect(status().isNotAcceptable())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(406))
                .andExpect(jsonPath("$.error").value("Not Acceptable"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.NOT_ACCEPTABLE))
                .andExpect(content().string(not(containsString("sensitive internal detail"))))
                .andDo(document("errors-not-acceptable", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void missingRequestPart_mapsTo400() throws Exception {
        mockMvc.perform(post("/test/missing-request-part"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.MISSING_REQUEST_PART));
    }

    @Test
    void multipartException_mapsTo400WithoutLeakingInternals() throws Exception {
        mockMvc.perform(post("/test/multipart-error"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.MALFORMED_MULTIPART_REQUEST))
                .andExpect(content().string(not(containsString("sensitive internal detail"))));
    }

    @ParameterizedTest
    @MethodSource("fixedResponseStatusMessages")
    void responseStatus_non5xx_usesFixedWordingAndNeverTheReason(int code, String expectedMessage)
            throws Exception {
        mockMvc.perform(post("/test/status/" + code))
                .andExpect(status().is(code))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andExpect(content().string(not(containsString("secret-key"))));
    }

    static Stream<Arguments> fixedResponseStatusMessages() {
        return Stream.of(
                Arguments.of(400, ErrorMessages.INVALID_REQUEST),
                Arguments.of(404, ErrorMessages.NOT_FOUND),
                Arguments.of(405, ErrorMessages.METHOD_NOT_ALLOWED),
                Arguments.of(415, ErrorMessages.UNSUPPORTED_MEDIA_TYPE),
                // Not in the fixed table: one neutral fallback, still never the reason.
                Arguments.of(409, ErrorMessages.INVALID_REQUEST));
    }

    @Test
    void responseStatus5xx_returnsGenericMessageAndDoesNotLeakReason() throws Exception {
        mockMvc.perform(post("/test/status-5xx"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.INTERNAL_SERVER_ERROR))
                .andExpect(content().string(not(containsString("sensitive internal detail"))));
    }

    @Test
    void unhandledException_mapsTo500WithoutLeakingMessage() throws Exception {
        mockMvc.perform(post("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.INTERNAL_SERVER_ERROR))
                .andExpect(content().string(not(containsString("sensitive internal detail"))))
                .andDo(document("errors-internal-server", responseFields(ERROR_RESPONSE)));
    }

    @Test
    void noResourceFound_mapsTo404NotInternalServerError() throws Exception {
        mockMvc.perform(post("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value(ErrorMessages.NOT_FOUND))
                .andDo(document("errors-not-found", responseFields(ERROR_RESPONSE)));
    }

    @RestController
    static class ThrowingController {

        @PostMapping("/test/validation")
        void validation(@Valid @RequestBody Payload payload) {
            // never reached for invalid payloads
        }

        @PostMapping("/test/malformed")
        void malformed(@RequestBody Payload payload) {
            // never reached for malformed bodies
        }

        @PostMapping("/test/bad-credentials")
        void badCredentials() {
            throw new BadCredentialsException("Invalid credentials");
        }

        @PostMapping("/test/email-not-verified")
        void emailNotVerified() {
            throw new EmailNotVerifiedException();
        }

        @PostMapping("/test/resource-not-found")
        void resourceNotFound() {
            throw new ResourceNotFoundException();
        }

        @PostMapping("/test/forbidden-action")
        void forbiddenAction() {
            throw new ForbiddenActionException();
        }

        @PostMapping("/test/conflict")
        void conflict() {
            throw new ConflictException();
        }

        @PostMapping("/test/invalid-request")
        void invalidRequest() {
            throw new InvalidRequestException();
        }

        @PostMapping("/test/rate-limit-exceeded")
        void rateLimitExceeded() {
            throw new RateLimitExceededException();
        }

        @PostMapping("/test/domain-subclass")
        void domainSubclass() {
            throw new MissingWidgetException("Widget 7 not found");
        }

        @PostMapping("/test/payload-too-large")
        void payloadTooLarge() {
            throw new PayloadTooLargeException();
        }

        @PostMapping("/test/wrapped-payload-too-large")
        void wrappedPayloadTooLarge() {
            throw new HttpMessageNotReadableException(
                    "body read aborted", new PayloadTooLargeException(), null);
        }

        @PostMapping("/test/unsupported-media-type-domain")
        void unsupportedMediaTypeDomain() {
            throw new UnsupportedMediaTypeException();
        }

        @PostMapping("/test/authentication-required")
        void authenticationRequired() {
            throw new AuthenticationRequiredException();
        }

        @PostMapping("/test/storage-error")
        void storageError() {
            throw new StorageException("Cannot write /var/data/secret-key.jpg");
        }

        @GetMapping("/test/events/{eventId}")
        void eventById(@PathVariable Long eventId) {
            // never reached: the path value cannot be bound to a Long
        }

        @PatchMapping("/test/venue-profile")
        void patchVenueProfile(@Valid @RequestBody VenueProfilePatch payload) {
            // never reached for invalid payloads
        }

        @PostMapping("/test/contact")
        void contact(@Valid @RequestBody ContactPayload payload) {
            // never reached for invalid payloads
        }

        @PostMapping("/test/max-upload-size")
        void maxUploadSize() {
            throw new MaxUploadSizeExceededException(1024L);
        }

        @PostMapping("/test/unsupported-media-type")
        void unsupportedMediaType() throws HttpMediaTypeNotSupportedException {
            throw new HttpMediaTypeNotSupportedException("sensitive internal detail");
        }

        @PostMapping("/test/method-not-supported")
        void methodNotSupported() throws HttpRequestMethodNotSupportedException {
            throw new HttpRequestMethodNotSupportedException("POST sensitive internal detail");
        }

        @PostMapping("/test/not-acceptable")
        void notAcceptable() throws HttpMediaTypeNotAcceptableException {
            throw new HttpMediaTypeNotAcceptableException("sensitive internal detail");
        }

        @PostMapping("/test/missing-request-part")
        void missingRequestPart() throws MissingServletRequestPartException {
            throw new MissingServletRequestPartException("image");
        }

        @PostMapping("/test/multipart-error")
        void multipartError() {
            throw new MultipartException("sensitive internal detail");
        }

        @PostMapping("/test/status/{code}")
        void statusWithReason(@PathVariable int code) {
            throw new ResponseStatusException(
                    HttpStatusCode.valueOf(code), "internal detail from /var/data/secret-key.jpg");
        }

        @PostMapping("/test/status-5xx")
        void status5xx() {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "sensitive internal detail");
        }

        @PostMapping("/test/boom")
        void boom() {
            throw new RuntimeException("sensitive internal detail");
        }

        @PostMapping("/test/not-found")
        void notFound() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.POST, "/test/not-found", "/test/not-found");
        }
    }

    static class MissingWidgetException extends ResourceNotFoundException {

        MissingWidgetException(String message) {
            super(message);
        }
    }

    record Payload(@NotBlank(message = "must not be blank") String name) {
    }

    record VenueProfilePatch(
            @NotBlank(message = "must not be blank") String venueName,
            @NotBlank(message = "must be a valid phone number") String phone) {
    }

    enum ContactCategory {
        COMPLAINT,
        IMPROVEMENT,
        QUERY
    }

    record ContactPayload(
            @NotNull(message = "must be one of the allowed categories") ContactCategory category,
            @NotBlank(message = "must not be blank") String name,
            @Email(message = "must be a well-formed email address") String email,
            @NotBlank(message = "must not be blank")
            @Size(max = 2000, message = "must be at most 2000 characters") String message) {
    }
}
