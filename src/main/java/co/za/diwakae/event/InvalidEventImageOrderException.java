package co.za.diwakae.event;

import co.za.diwakae.common.exception.InvalidRequestException;

/**
 * The requested image order is not the complete, duplicate-free set of the event's own image ids.
 */
public class InvalidEventImageOrderException extends InvalidRequestException {

    public InvalidEventImageOrderException(String reason) {
        super(reason);
    }
}
