package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.dto.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Objects;

/**
 * Maps every exception a request can surface to the single {@link ErrorResponse} body shape.
 *
 * <p>This class only chooses the status and safe message for each exception; response construction
 * belongs to {@link ErrorResponseFactory}, and validation message rendering to
 * {@link ValidationErrorFormatter}. Spring resolves the most specific handler first, so a feature
 * subclass of a domain exception is answered by its nearest base mapping. Internal detail is
 * logged at the point it is known, never written to the response.</p>
 *
 * <p>The {@link Exception} handler is the terminal mapping required by the API contract: anything
 * not mapped above becomes a {@code 500} with a generic message, and the throwable is logged with
 * its cause so the failure is never swallowed. It is the one deliberate catch-all in the
 * application; every other handler names the exact framework or domain type it understands.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Guards the cause walk against a self-referencing or very deep cause chain. */
    private static final int MAX_CAUSE_DEPTH = 10;

    private final ErrorResponseFactory errorResponses;
    private final ValidationErrorFormatter validationErrors;

    public GlobalExceptionHandler(
            ErrorResponseFactory errorResponses,
            ValidationErrorFormatter validationErrors) {
        this.errorResponses = Objects.requireNonNull(errorResponses, "errorResponses");
        this.validationErrors = Objects.requireNonNull(validationErrors, "validationErrors");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        return errorResponses.create(HttpStatus.BAD_REQUEST, validationErrors.format(ex));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleMalformedRequest(HttpMessageNotReadableException ex) {
        // The body-size filter aborts the stream mid-read; the converter can only report that as
        // unreadable input, so the real cause decides between 413 and a genuinely malformed body.
        if (causedByPayloadTooLarge(ex)) {
            return errorResponses.create(HttpStatus.CONTENT_TOO_LARGE, ErrorMessages.PAYLOAD_TOO_LARGE);
        }
        return errorResponses.create(HttpStatus.BAD_REQUEST, ErrorMessages.MALFORMED_REQUEST_BODY);
    }

    private static boolean causedByPayloadTooLarge(Throwable throwable) {
        Throwable cause = throwable.getCause();
        for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (cause instanceof PayloadTooLargeException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials() {
        return errorResponses.create(HttpStatus.UNAUTHORIZED, ErrorMessages.INVALID_CREDENTIALS);
    }

    @ExceptionHandler(EmailNotVerifiedException.class)
    public ResponseEntity<ErrorResponse> handleEmailNotVerified() {
        return errorResponses.create(HttpStatus.FORBIDDEN, ErrorMessages.EMAIL_NOT_VERIFIED);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
        return errorResponses.create(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(ForbiddenActionException.class)
    public ResponseEntity<ErrorResponse> handleForbiddenAction(ForbiddenActionException ex) {
        return errorResponses.create(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        return errorResponses.create(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequest(InvalidRequestException ex) {
        return errorResponses.create(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleRateLimitExceeded(RateLimitExceededException ex) {
        return errorResponses.create(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    public ResponseEntity<ErrorResponse> handlePayloadTooLarge(PayloadTooLargeException ex) {
        return errorResponses.create(HttpStatus.CONTENT_TOO_LARGE, ex.getMessage());
    }

    @ExceptionHandler(UnsupportedMediaTypeException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(UnsupportedMediaTypeException ex) {
        return errorResponses.create(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getMessage());
    }

    @ExceptionHandler(AuthenticationRequiredException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationRequired(AuthenticationRequiredException ex) {
        return errorResponses.create(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ErrorResponse> handleStorage(StorageException ex) {
        log.error("Storage operation failed", ex);
        return errorResponses.create(HttpStatus.INTERNAL_SERVER_ERROR, ErrorMessages.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        // A path/query value that cannot be bound (for example a non-numeric id) is a client error,
        // not a server error. The offending value is deliberately not echoed back.
        return errorResponses.create(HttpStatus.BAD_REQUEST, ex.getName() + ": " + ErrorMessages.INVALID_PARAMETER_VALUE);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSizeExceeded() {
        return errorResponses.create(HttpStatus.CONTENT_TOO_LARGE, ErrorMessages.UPLOAD_TOO_LARGE);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType() {
        return errorResponses.create(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorMessages.UNSUPPORTED_MEDIA_TYPE);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported() {
        return errorResponses.create(HttpStatus.METHOD_NOT_ALLOWED, ErrorMessages.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotAcceptable() {
        return errorResponses.create(HttpStatus.NOT_ACCEPTABLE, ErrorMessages.NOT_ACCEPTABLE);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingRequestPart() {
        return errorResponses.create(HttpStatus.BAD_REQUEST, ErrorMessages.MISSING_REQUEST_PART);
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponse> handleMultipart() {
        return errorResponses.create(HttpStatus.BAD_REQUEST, ErrorMessages.MALFORMED_MULTIPART_REQUEST);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null || status.is5xxServerError()) {
            log.error("Server error mapped from ResponseStatusException", ex);
            return errorResponses.create(HttpStatus.INTERNAL_SERVER_ERROR, ErrorMessages.INTERNAL_SERVER_ERROR);
        }
        return errorResponses.create(status, fixedMessageFor(status));
    }

    /**
     * Deliberately ignores {@link ResponseStatusException#getReason()}. The reason is supplied by
     * whoever threw the exception — including libraries and future code — and can carry paths,
     * SQL, tokens or other internal detail straight into a client-visible body. Fixed wording per
     * status keeps this handler safe no matter what a throw site writes. Do not "restore" the
     * reason: add a constant to {@link ErrorMessages} and extend this table instead.
     */
    private static String fixedMessageFor(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> ErrorMessages.INVALID_REQUEST;
            case NOT_FOUND -> ErrorMessages.NOT_FOUND;
            case METHOD_NOT_ALLOWED -> ErrorMessages.METHOD_NOT_ALLOWED;
            case UNSUPPORTED_MEDIA_TYPE -> ErrorMessages.UNSUPPORTED_MEDIA_TYPE;
            // One neutral wording for every other client-error status, so an unmapped code
            // cannot become a channel for exception text.
            default -> ErrorMessages.INVALID_REQUEST;
        };
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound() {
        return errorResponses.create(HttpStatus.NOT_FOUND, ErrorMessages.NOT_FOUND);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnhandled(Exception ex) {
        log.error("Unhandled exception mapped to 500", ex);
        return errorResponses.create(HttpStatus.INTERNAL_SERVER_ERROR, ErrorMessages.INTERNAL_SERVER_ERROR);
    }
}
