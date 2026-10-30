package co.za.diwakae.venue;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * No profile row exists for the authenticated account.
 *
 * <p>{@code co.za.diwakae.common.exception.GlobalExceptionHandler} has no venue domain mappings, and
 * this feature must not add an advice like the event feature did. Extending
 * {@link ResponseStatusException} lets the existing common handler map it with the right status
 * and message.</p>
 */
public class VenueProfileNotFoundException extends ResponseStatusException {

    public VenueProfileNotFoundException() {
        super(HttpStatus.NOT_FOUND, "Venue profile not found");
    }
}
