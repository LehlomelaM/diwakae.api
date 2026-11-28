package co.za.diwakae.venue;

import co.za.diwakae.common.exception.ResourceNotFoundException;

/**
 * No profile row exists for the authenticated account.
 *
 * <p>Mapped to {@code 404} by {@code co.za.diwakae.common.exception.GlobalExceptionHandler} through
 * the shared {@link ResourceNotFoundException} base type.</p>
 */
public class VenueProfileNotFoundException extends ResourceNotFoundException {

    public VenueProfileNotFoundException() {
        super("Venue profile not found");
    }
}
