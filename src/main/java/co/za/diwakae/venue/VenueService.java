package co.za.diwakae.venue;

import co.za.diwakae.event.VenueSummary;
import co.za.diwakae.event.VenueSummaryProvider;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;

/**
 * Thin read-only adapter for the event feature's {@link VenueSummaryProvider} seam.
 *
 * <p>The event feed must not reach into the venue entities or repositories. This adapter publishes
 * only the two read methods that seam needs and delegates both to {@link VenueProfileService}, so
 * the venue profile rules stay in one service.</p>
 */
@Service
public class VenueService implements VenueSummaryProvider {

    private final VenueProfileService venueProfileService;

    public VenueService(VenueProfileService venueProfileService) {
        this.venueProfileService = Objects.requireNonNull(
                venueProfileService, "venueProfileService");
    }

    @Override
    public Map<Long, VenueSummary> summariesFor(Collection<Long> venueProfileIds) {
        return venueProfileService.summariesFor(venueProfileIds);
    }

    @Override
    public boolean isOwnedBy(Long venueProfileId, Long userId) {
        return venueProfileService.isOwnedBy(venueProfileId, userId);
    }
}
