package co.za.diwakae.event;

import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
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
    public ResponseEntity<EventResponse> createEvent(
            @Valid @RequestBody EventRequest request,
            @AuthenticationPrincipal String venueEmail) {
        return ResponseEntity.ok(eventService.createEvent(request, venueEmail));
    }

    @GetMapping
    public ResponseEntity<Page<EventResponse>> getEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) Long cityId,
            @RequestParam(required = false) Long genreId) {
        return ResponseEntity.ok(eventService.getEvents(page, size, new EventFilter(cityId, genreId)));
    }

    @GetMapping("/filters")
    public ResponseEntity<EventFiltersResponse> getFilters() {
        return ResponseEntity.ok(eventService.getFilters());
    }
}