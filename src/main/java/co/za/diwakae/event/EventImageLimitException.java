package co.za.diwakae.event;

import co.za.diwakae.common.exception.InvalidRequestException;

/**
 * An event already holds the maximum of three images, so another upload cannot be accepted.
 * Distinct from {@link InvalidEventException}: the event payload is valid, but its image collection
 * is full.
 */
public class EventImageLimitException extends InvalidRequestException {

    public EventImageLimitException(int maximum) {
        super("An event may have at most " + maximum + " images");
    }
}
