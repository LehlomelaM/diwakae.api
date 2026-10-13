package co.za.diwakae.event;

import jakarta.persistence.criteria.JoinType;
import org.springframework.data.jpa.domain.PredicateSpecification;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The single, composable filter for the public event feed.
 *
 * <p>
 * Every feed filter is expressed as one optional field on this record and
 * translated into a
 * {@link PredicateSpecification}. Adding a new filter (date range, "upcoming",
 * ...) means adding a
 * field here and a private predicate method; it does <em>not</em> mean adding a
 * new query method or
 * endpoint.
 * </p>
 */
public record EventFilter(Long cityId, Long genreId, boolean upcoming) {

    public static EventFilter empty() {
        return new EventFilter(null, null, false);
    }

    /**
     * Combines the active filter fields into a single predicate. Unset fields do
     * not participate,
     * so an empty filter matches every event.
     */
    public PredicateSpecification<Event> toSpecification() {
        List<PredicateSpecification<Event>> specifications = new ArrayList<>();
        if (cityId != null) {
            specifications.add(cityId(cityId));
        }
        if (genreId != null) {
            specifications.add(genreId(genreId));
        }
        if (upcoming) {
            specifications.add(upcomingPredicate());
        }
        return PredicateSpecification.allOf(specifications);
    }

    private static PredicateSpecification<Event> cityId(Long cityId) {
        return (from, cb) -> cb.equal(from.get("city").get("id"), cityId);
    }

    private static PredicateSpecification<Event> genreId(Long genreId) {
        return (from, cb) -> cb.equal(from.join("genres", JoinType.INNER).get("genre").get("id"), genreId);
    }

    private static PredicateSpecification<Event> upcomingPredicate() {
        return (from, cb) -> cb.greaterThanOrEqualTo(from.<OffsetDateTime>get("eventDate"), OffsetDateTime.now());
    }
}
