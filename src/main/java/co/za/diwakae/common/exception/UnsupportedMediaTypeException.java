package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * The uploaded content is not a media type the server supports.
 *
 * <p>Mapped to {@code 415} by {@link GlobalExceptionHandler}. Features extend this type and supply a
 * safe message that names only the accepted types, never parser internals.</p>
 */
public class UnsupportedMediaTypeException extends RuntimeException {

    public UnsupportedMediaTypeException() {
        super(ErrorMessages.UNSUPPORTED_MEDIA_TYPE);
    }

    public UnsupportedMediaTypeException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public UnsupportedMediaTypeException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
