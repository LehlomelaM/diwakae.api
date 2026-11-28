package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

import java.util.Objects;

/**
 * A server-side storage step failed: writing, deleting, or reading stored content.
 *
 * <p>Mapped to {@code 500} by {@link GlobalExceptionHandler}. The message and cause may contain
 * internal detail, so the handler logs them and always answers with the generic
 * {@link ErrorMessages#INTERNAL_SERVER_ERROR} body. Nothing from this exception reaches the client.</p>
 */
public class StorageException extends RuntimeException {

    public StorageException() {
        super(ErrorMessages.STORAGE_ERROR);
    }

    public StorageException(String message) {
        super(Objects.requireNonNull(message, "message"));
    }

    public StorageException(String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
    }
}
