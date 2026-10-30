package co.za.diwakae.event;

import co.za.diwakae.common.exception.ForbiddenActionException;

/**
 * The authenticated venue does not own the event it tried to change.
 *
 * <p>Used only by the image endpoints, which answer 403 for another venue's event. The single-event
 * {@code PATCH}/{@code DELETE} endpoints answer {@link EventNotFoundException} instead, so they do
 * not confirm that an event the caller cannot change exists.</p>
 */
public class EventForbiddenException extends ForbiddenActionException {

    public EventForbiddenException() {
        super("You do not own this event");
    }
}
