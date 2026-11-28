package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The request breaks a business rule that Bean Validation cannot express.
 *
 * <p>Mapped to {@code 400} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message that names the offending field only, never internal values.</p>
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException() {
        super(ErrorMessages.INVALID_REQUEST);
    }

    public InvalidRequestException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public InvalidRequestException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
