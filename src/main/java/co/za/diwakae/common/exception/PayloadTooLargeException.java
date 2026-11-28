package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The request body is larger than the server accepts.
 *
 * <p>Mapped to {@code 413} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message; the actual size limit need not be revealed.</p>
 */
public class PayloadTooLargeException extends RuntimeException {

    public PayloadTooLargeException() {
        super(ErrorMessages.PAYLOAD_TOO_LARGE);
    }

    public PayloadTooLargeException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public PayloadTooLargeException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
