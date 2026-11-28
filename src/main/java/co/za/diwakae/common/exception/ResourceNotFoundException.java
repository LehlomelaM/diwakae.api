package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * A requested resource does not exist, or the caller must not be told that it does.
 *
 * <p>Mapped to {@code 404} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message that names only the missing thing, never storage or SQL detail.</p>
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException() {
        super(ErrorMessages.RESOURCE_NOT_FOUND);
    }

    public ResourceNotFoundException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public ResourceNotFoundException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
