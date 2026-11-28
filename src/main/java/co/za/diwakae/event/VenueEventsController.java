package co.za.diwakae.event;

import co.za.diwakae.event.dto.EventResponse;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A venue page's public event list, past and future.
 *
 * <p>Lives under {@code /api/venues/{venueId}/events} so the path names the venue page it belongs
 * to. The event feature owns the query and the mapping; the venue feature must not duplicate it.
 * There is deliberately no method-level role check: this is public read data like the main feed.</p>
 */
@RestController
@RequestMapping("/api/venues/{venueId}/events")
public class VenueEventsController {

    private final EventFeedService eventFeedService;

    public VenueEventsController(EventFeedService eventFeedService) {
        this.eventFeedService = eventFeedService;
    }

    @GetMapping
    public ResponseEntity<Page<EventResponse>> getVenueEvents(
            @PathVariable Long venueId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(eventFeedService.getEventsForVenueProfile(venueId, page, size));
    }
}
