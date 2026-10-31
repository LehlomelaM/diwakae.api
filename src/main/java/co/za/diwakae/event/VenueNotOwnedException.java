package co.za.diwakae.event;

import co.za.diwakae.common.exception.ResourceNotFoundException;

/**
 * The requested venue page does not exist or is not owned by the caller.
 *
 * <p>Creation answers 404 for both cases so an account cannot probe for venue pages it does not
 * own, and because the caller must choose one of its own pages in the request body.</p>
 */
public class VenueNotOwnedException extends ResourceNotFoundException {

    public VenueNotOwnedException() {
        super("Venue not found");
    }
}
