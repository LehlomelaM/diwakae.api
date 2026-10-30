package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The caller is not authenticated, or the authenticated principal no longer resolves.
 *
 * <p>Mapped to {@code 401} by {@link GlobalExceptionHandler}. Distinct from
 * {@link ForbiddenActionException} ({@code 403}): here the caller has not proved who it is, or the
 * principal is gone; a forbidden caller is authenticated but not allowed.</p>
 */
public class AuthenticationRequiredException extends RuntimeException {

    public AuthenticationRequiredException() {
        super(ErrorMessages.AUTHENTICATION_REQUIRED);
    }

    public AuthenticationRequiredException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public AuthenticationRequiredException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
