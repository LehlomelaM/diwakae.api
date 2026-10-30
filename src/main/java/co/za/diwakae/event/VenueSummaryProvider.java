package co.za.diwakae.event;

import java.util.Collection;
import java.util.Map;

/**
 * Read-only cross-feature seam for the venue profile data the event feed must show.
 *
 * <p>{@code diwakae-venue} owns the {@code venue_profiles}/{@code venue_images} entities; the event
 * feature must not reach into them. It therefore publishes this narrow query interface and injects
 * it as an optional collaborator: when no implementation is registered the feed still works and
 * falls back to the account's own {@code users.name} with no profile image, which is exactly the
 * pre-MVP2 behaviour. {@code VenueService} is expected to implement it (one batch call per page, no
 * N+1) once the venue profile exists.</p>
 *
 * <p>Keys are venue <em>account</em> ids ({@code users.id}), the same value stored in
 * {@code events.venue_id}.</p>
 */
public interface VenueSummaryProvider {

    /**
     * @return the summary for each id that has a profile; ids without one are absent from the map,
     *         never mapped to {@code null}. Returns an empty map for an empty input.
     */
    Map<Long, VenueSummary> summariesFor(Collection<Long> venueAccountIds);
}
