package co.za.diwakae.venue;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The requested image does not exist on the caller's own profile. Another venue's image answers
 * 404, never 403, so the endpoint cannot confirm that a foreign image exists.
 */
public class VenueImageNotFoundException extends ResponseStatusException {

    public VenueImageNotFoundException() {
        super(HttpStatus.NOT_FOUND, "Venue image not found");
    }
}
