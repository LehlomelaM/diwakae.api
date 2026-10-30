package co.za.diwakae.event;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.dto.ErrorResponse;
import co.za.diwakae.event.image.ImageTooLargeException;
import co.za.diwakae.event.image.InvalidImageException;
import co.za.diwakae.event.image.InvalidMediaKeyException;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.UnsupportedImageTypeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

/**
 * Maps the event feature's domain exceptions to the shared {@link ErrorResponse} body.
 *
 * <p>This advice exists because {@code co.za.diwakae.common.exception.GlobalExceptionHandler} - which
 * owns the error contract and is not this feature's to change - has no generic handler for domain
 * exceptions yet; its catch-all {@code Exception} handler would turn a missing event into a 500. The
 * advice runs first ({@link Ordered#HIGHEST_PRECEDENCE}) so the event types win over that catch-all.
 * Once {@code diwakae-common} adds those mappings, delete this class and the standard handler takes
 * over: the exceptions themselves carry no HTTP knowledge.</p>
 *
 * <p>4xx responses keep the developer-authored message; 5xx responses log the cause and answer with
 * the generic text, so no file path, SQL or stack trace reaches a public endpoint.</p>
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class EventExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(EventExceptionHandler.class);

    @ExceptionHandler(EventNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleEventNotFound(EventNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(EventImageNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleEventImageNotFound(EventImageNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(EventForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleEventForbidden(EventForbiddenException ex) {
        return build(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(InvalidEventException.class)
    public ResponseEntity<ErrorResponse> handleInvalidEvent(InvalidEventException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(InvalidPaginationException.class)
    public ResponseEntity<ErrorResponse> handleInvalidPagination(InvalidPaginationException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(VenueAccountMissingException.class)
    public ResponseEntity<ErrorResponse> handleVenueAccountMissing(VenueAccountMissingException ex) {
        return build(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(InvalidImageException.class)
    public ResponseEntity<ErrorResponse> handleInvalidImage(InvalidImageException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(UnsupportedImageTypeException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedImageType(UnsupportedImageTypeException ex) {
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getMessage());
    }

    @ExceptionHandler(ImageTooLargeException.class)
    public ResponseEntity<ErrorResponse> handleImageTooLarge(ImageTooLargeException ex) {
        return build(HttpStatus.CONTENT_TOO_LARGE, ex.getMessage());
    }

    @ExceptionHandler(InvalidMediaKeyException.class)
    public ResponseEntity<ErrorResponse> handleInvalidMediaKey(InvalidMediaKeyException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(MediaStorageException.class)
    public ResponseEntity<ErrorResponse> handleMediaStorage(MediaStorageException ex) {
        log.error("Media storage operation failed", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, ErrorMessages.INTERNAL_SERVER_ERROR);
    }

    private static ResponseEntity<ErrorResponse> build(HttpStatus status, String message) {
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message);
        return ResponseEntity.status(status).body(body);
    }
}
