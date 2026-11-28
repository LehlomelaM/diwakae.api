package co.za.diwakae.event;

import co.za.diwakae.common.exception.ResourceNotFoundException;

/** The event exists and is owned by the caller, but it has no image with the requested id. */
public class EventImageNotFoundException extends ResourceNotFoundException {

    public EventImageNotFoundException() {
        super("Event image not found");
    }
}
