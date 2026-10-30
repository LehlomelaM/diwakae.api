package co.za.diwakae.venue;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A fourth image was uploaded; a venue profile may hold at most three. */
public class VenueImageLimitException extends ResponseStatusException {

    public VenueImageLimitException(String reason) {
        super(HttpStatus.CONFLICT, reason);
    }
}
