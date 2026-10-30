package co.za.diwakae.event;

import co.za.diwakae.auth.AuthenticatedUser;
import co.za.diwakae.event.dto.EventResponse;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The authenticated venue's own events, past and future.
 *
 * <p>Lives under {@code /api/venues/me/events}, not {@code /api/events/mine}, because the latter
 * collides with {@code /api/events/{id}}. The event feature owns the query and the mapping; the
 * venue feature must not duplicate it. {@code /api/venues/**} is already VENUE-only in the security
 * chain; the method annotation keeps the rule true even if that URL rule changes.</p>
 */
@RestController
@RequestMapping("/api/venues/me/events")
public class MyEventsController {

    private final EventService eventService;

    public MyEventsController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<Page<EventResponse>> getMyEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(eventService.getEventsForVenue(venue.id(), page, size));
    }
}
