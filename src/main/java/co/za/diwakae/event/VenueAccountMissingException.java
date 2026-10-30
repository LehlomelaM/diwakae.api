package co.za.diwakae.event;

/**
 * The request carried a valid token for a venue account that no longer exists (for example, it was
 * deleted after the token was issued). The caller is authenticated but cannot be resolved, so the
 * answer is 401 rather than a 500 from a missing row.
 */
public class VenueAccountMissingException extends RuntimeException {

    public VenueAccountMissingException() {
        super("Authenticated venue not found");
    }
}
