package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The caller has made too many requests in the allowed window.
 *
 * <p>Mapped to {@code 429} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message; no window size or client identity is exposed.</p>
 */
public class RateLimitExceededException extends RuntimeException {

    public RateLimitExceededException() {
        super(ErrorMessages.RATE_LIMIT_EXCEEDED);
    }

    public RateLimitExceededException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public RateLimitExceededException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
