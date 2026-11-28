package co.za.diwakae.event;

import java.util.Collection;
import java.util.Map;

/**
 * Read-only cross-feature seam for the venue profile data the event feed must show, plus the
 * ownership check event writes need.
 *
 * <p>{@code diwakae-venue} owns the {@code venue_profiles}/{@code venue_images} entities; the event
 * feature must not reach into them. It therefore publishes this narrow query interface and injects
 * it as an optional collaborator: when no implementation is registered the context still starts,
 * reads fall back to an empty summary and every ownership check fails closed. {@code VenueService}
 * is expected to implement it (one batch call per page, no N+1) once the venue profile exists.</p>
 *
 * <p>Keys are venue <em>profile</em> ids ({@code venue_profiles.id}), the same value stored in
 * {@code events.venue_profile_id} and exposed as {@code EventResponse.venueId}. Each
 * {@link VenueSummary} carries a non-null {@link VenueSummary#NO_IMAGE} sentinel instead of a null
 * URL when the profile has no image.</p>
 */
public interface VenueSummaryProvider {

    /**
     * @return the summary for each id that has a profile; ids without one are absent from the map,
     *         never mapped to {@code null}. Returns an empty map for an empty input.
     */
    Map<Long, VenueSummary> summariesFor(Collection<Long> venueProfileIds);

    /**
     * @return true only when the venue page exists and belongs to the given account.
     */
    boolean isOwnedBy(Long venueProfileId, Long userId);
}
