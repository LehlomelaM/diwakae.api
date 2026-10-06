package co.za.diwakae.event.dto;

import co.za.diwakae.city.dto.CityResponse;
import co.za.diwakae.genre.dto.GenreResponse;

import java.util.List;

/**
 * Single payload backing the event feed filter UI, so the frontend only needs one call.
 *
 * @param genres    all genres, sorted by name
 * @param cities    all cities, sorted by name
 * @param dateRange earliest/latest event dates, or {@code null} when there are no events
 */
public record EventFiltersResponse(
        List<GenreResponse> genres,
        List<CityResponse> cities,
        EventDateRangeResponse dateRange) {
}
