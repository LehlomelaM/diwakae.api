package co.za.diwakae.event;

import co.za.diwakae.common.exception.InvalidRequestException;

/**
 * The submitted event values break a business rule that Bean Validation cannot express: a date in
 * the past, an unknown city or genre, a rejected genre count, or an event that already holds the
 * maximum number of images.
 *
 * <p>The message is safe to return to the client; it names the offending field only.</p>
 */
public class InvalidEventException extends InvalidRequestException {

    public InvalidEventException(String message) {
        super(message);
    }
}
