package co.za.diwakae.event.dto;

/**
 * A genre attached to an event, carrying the display {@code position}. {@code position == 1} is the
 * "main" genre by convention; it carries no business meaning beyond ordering.
 */
public record EventGenreResponse(Long genreId, String genreName, int position) {
}
