package co.za.diwakae.venue;

import co.za.diwakae.common.exception.InvalidRequestException;

/** A profile update field is present but invalid, for example a blank required value. */
public class InvalidVenueProfileException extends InvalidRequestException {

    public InvalidVenueProfileException(String reason) {
        super(reason);
    }
}
