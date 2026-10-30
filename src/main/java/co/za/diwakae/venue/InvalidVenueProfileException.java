package co.za.diwakae.venue;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A profile update field is present but invalid, for example a blank required value. */
public class InvalidVenueProfileException extends ResponseStatusException {

    public InvalidVenueProfileException(String reason) {
        super(HttpStatus.BAD_REQUEST, reason);
    }
}
