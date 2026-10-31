package co.za.diwakae.venue;

import co.za.diwakae.common.exception.InvalidRequestException;

/**
 * The requested image order is not the complete, duplicate-free set of the venue's own image ids.
 */
public class InvalidVenueImageOrderException extends InvalidRequestException {

    public InvalidVenueImageOrderException(String reason) {
        super(reason);
    }
}
