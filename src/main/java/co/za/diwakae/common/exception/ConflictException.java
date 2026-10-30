package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The request conflicts with the current state of a resource, for example a duplicate unique value
 * or a limit that is already reached.
 *
 * <p>Mapped to {@code 409} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message.</p>
 */
public class ConflictException extends RuntimeException {

    public ConflictException() {
        super(ErrorMessages.CONFLICT);
    }

    public ConflictException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public ConflictException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
