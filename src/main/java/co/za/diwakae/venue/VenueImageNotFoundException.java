package co.za.diwakae.venue;

import co.za.diwakae.common.exception.ResourceNotFoundException;

/**
 * The requested image does not exist on the caller's own profile. Another venue's image answers
 * 404, never 403, so the endpoint cannot confirm that a foreign image exists.
 */
public class VenueImageNotFoundException extends ResourceNotFoundException {

    public VenueImageNotFoundException() {
        super("Venue image not found");
    }
}
