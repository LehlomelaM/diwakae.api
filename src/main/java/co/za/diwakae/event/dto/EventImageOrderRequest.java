package co.za.diwakae.event.dto;

import java.util.List;

/**
 * The complete set of an event's image ids in the desired display order. The first id becomes
 * position 1, the event's cover image.
 */
public record EventImageOrderRequest(List<Long> imageIds) {
}
