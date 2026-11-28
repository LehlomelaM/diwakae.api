package co.za.diwakae.common.exception;

import co.za.diwakae.common.dto.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Builds the published {@link ErrorResponse} body and wraps it in an HTTP response.
 *
 * <p>One job: turn a status and a client-safe message into the single error shape. It owns the
 * clock used for the timestamp, so the timestamp is deterministic in tests, and it never reads
 * exception internals. Splitting this out keeps {@link GlobalExceptionHandler} to mapping only.</p>
 */
@Component
public class ErrorResponseFactory {

    private final Clock clock;

    /**
     * Production constructor. Spring picks this one; the clock reads the real time.
     */
    public ErrorResponseFactory() {
        this(Clock.systemUTC());
    }

    /**
     * Test seam: inject a fixed clock without mocking a framework type.
     */
    public ErrorResponseFactory(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public ResponseEntity<ErrorResponse> create(HttpStatus status, String message) {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(message, "message");

        ErrorResponse body = new ErrorResponse(
                Instant.now(clock),
                status.value(),
                status.getReasonPhrase(),
                message);
        return ResponseEntity.status(status).body(body);
    }
}
