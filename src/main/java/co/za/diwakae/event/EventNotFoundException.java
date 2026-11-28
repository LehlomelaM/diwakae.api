package co.za.diwakae.event;

import co.za.diwakae.common.exception.ResourceNotFoundException;

/**
 * No event exists for the requested id, or the caller must not be told that it exists.
 *
 * <p>The second meaning is deliberate: {@code PATCH}/{@code DELETE} answer 404 for an event owned by
 * another account's venue page, so a caller cannot probe for ids it does not own. Image endpoints
 * keep their 403 through {@link EventForbiddenException}, because that behaviour predates this rule
 * and is part of the documented image contract.</p>
 */
public class EventNotFoundException extends ResourceNotFoundException {

    public EventNotFoundException() {
        super("Event not found");
    }
}
