package co.za.diwakae.venue;

import co.za.diwakae.common.exception.ConflictException;

/** A fourth image was uploaded; a venue profile may hold at most three. */
public class VenueImageLimitException extends ConflictException {

    public VenueImageLimitException(String reason) {
        super(reason);
    }
}
