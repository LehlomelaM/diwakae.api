package co.za.diwakae.event;

import co.za.diwakae.common.exception.InvalidRequestException;

/**
 * A {@code page}/{@code size} pair outside the supported range. The limit is rejected rather than
 * clamped so a caller can never believe it received a full page when the server silently shrank it.
 */
public class InvalidPaginationException extends InvalidRequestException {

    public InvalidPaginationException(String message) {
        super(message);
    }
}
