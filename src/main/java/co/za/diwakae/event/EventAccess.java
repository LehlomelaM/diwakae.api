package co.za.diwakae.event;

import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Optional;

/**
 * The one place event writes ask whether the caller owns the venue page behind an event.
 *
 * <p>Ownership lives in the venue feature; this collaborator wraps the optional
 * {@link VenueSummaryProvider} seam and fails closed when no implementation is registered. The two
 * event-level checks differ on purpose: image endpoints answer 403 for another account's event,
 * while {@code PATCH}/{@code DELETE} answer 404 so an id cannot be probed.</p>
 */
@Component
public class EventAccess {

    private final Optional<VenueSummaryProvider> venueSummaryProvider;

    public EventAccess(Optional<VenueSummaryProvider> venueSummaryProvider) {
        this.venueSummaryProvider = Objects.requireNonNull(
                venueSummaryProvider, "venueSummaryProvider");
    }

    /** Creation names a venue page explicitly; a page the caller does not own is a 404. */
    public void requireVenueOwned(Long venueProfileId, Long userId) {
        if (!isOwnedBy(venueProfileId, userId)) {
            throw new VenueNotOwnedException();
        }
    }

    /** Image endpoints: another account's event is forbidden. */
    public void requireOwner(Event event, Long userId) {
        if (!isOwnedBy(event.getVenueProfileId(), userId)) {
            throw new EventForbiddenException();
        }
    }

    /** Single-event writes: another account's event is reported as missing. */
    public void requireOwnerOrHide(Event event, Long userId) {
        if (!isOwnedBy(event.getVenueProfileId(), userId)) {
            throw new EventNotFoundException();
        }
    }

    /**
     * Without a provider no venue page can be proven to belong to the caller, so the answer is
     * false rather than letting an unverifiable write through.
     */
    private boolean isOwnedBy(Long venueProfileId, Long userId) {
        if (venueProfileId == null || userId == null) {
            return false;
        }
        return venueSummaryProvider
                .map(provider -> provider.isOwnedBy(venueProfileId, userId))
                .orElse(false);
    }
}
