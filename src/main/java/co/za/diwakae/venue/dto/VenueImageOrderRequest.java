package co.za.diwakae.venue.dto;

import java.util.List;

/**
 * The complete set of a venue page's image ids in the desired display order. Position 1 is the
 * venue's cover image, the one shown on event cards.
 */
public record VenueImageOrderRequest(List<Long> imageIds) {
}
