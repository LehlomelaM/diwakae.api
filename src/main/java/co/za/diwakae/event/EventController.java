package co.za.diwakae.event;

import co.za.diwakae.auth.AuthenticatedUser;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<EventResponse> createEvent(
            @Valid @RequestBody EventRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(eventService.createEvent(request, venue.id()));
    }

    @GetMapping
    public ResponseEntity<Page<EventResponse>> getEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) Long cityId,
            @RequestParam(required = false) Long genreId,
            @RequestParam(defaultValue = "true") boolean upcoming) {
        return ResponseEntity.ok(eventService.getEvents(page, size, new EventFilter(cityId, genreId, upcoming)));
    }

    @GetMapping("/filters")
    public ResponseEntity<EventFiltersResponse> getFilters() {
        return ResponseEntity.ok(eventService.getFilters());
    }
}