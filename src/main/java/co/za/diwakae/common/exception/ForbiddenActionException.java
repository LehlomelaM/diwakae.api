package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The caller is authenticated but may not perform the requested action.
 *
 * <p>Mapped to {@code 403} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message that does not reveal whether the hidden resource exists.</p>
 */
public class ForbiddenActionException extends RuntimeException {

    public ForbiddenActionException() {
        super(ErrorMessages.FORBIDDEN_ACTION);
    }

    public ForbiddenActionException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public ForbiddenActionException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
