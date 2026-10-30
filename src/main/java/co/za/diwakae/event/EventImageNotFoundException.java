package co.za.diwakae.event;

/** The event exists and is owned by the caller, but it has no image with the requested id. */
public class EventImageNotFoundException extends RuntimeException {

    public EventImageNotFoundException() {
        super("Event image not found");
    }
}
