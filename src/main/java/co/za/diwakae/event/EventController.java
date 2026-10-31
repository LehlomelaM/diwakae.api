package co.za.diwakae.event;

import co.za.diwakae.auth.AuthenticatedUser;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventImageOrderRequest;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventPatchRequest;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;
    private final EventFeedService eventFeedService;
    private final EventImageService eventImageService;

    public EventController(EventService eventService,
                           EventFeedService eventFeedService,
                           EventImageService eventImageService) {
        this.eventService = eventService;
        this.eventFeedService = eventFeedService;
        this.eventImageService = eventImageService;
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
        return ResponseEntity.ok(
                eventFeedService.getEvents(page, size, new EventFilter(cityId, genreId, upcoming)));
    }

    @GetMapping("/filters")
    public ResponseEntity<EventFiltersResponse> getFilters() {
        return ResponseEntity.ok(eventFeedService.getFilters());
    }

    /** Public detail view: direct links and the venue edit form both load an event this way. */
    @GetMapping("/{eventId}")
    public ResponseEntity<EventResponse> getEvent(@PathVariable Long eventId) {
        return ResponseEntity.ok(eventService.getEvent(eventId));
    }

    /**
     * Partial update, owner only. The security chain requires the {@code VENUE} role for
     * {@code PATCH /api/events/*}; {@code @PreAuthorize} repeats that check as defence in depth,
     * and ownership is enforced in the service, which answers 404 for another venue's event.
     */
    @PatchMapping("/{eventId}")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<EventResponse> updateEvent(
            @PathVariable Long eventId,
            @Valid @RequestBody EventPatchRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(eventService.updateEvent(eventId, request, venue.id()));
    }

    /**
     * Hard delete, owner only. The security chain requires the {@code VENUE} role for
     * {@code DELETE /api/events/*}; {@code @PreAuthorize} repeats that check as defence in depth,
     * and ownership is enforced in the service, which answers 404 for another venue's event.
     */
    @DeleteMapping("/{eventId}")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<Void> deleteEvent(
            @PathVariable Long eventId,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        eventService.deleteEvent(eventId, venue.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/{eventId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<EventImageResponse> addImage(
            @PathVariable Long eventId,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(eventImageService.addImage(eventId, file, venue.id()));
    }

    @PutMapping("/{eventId}/images/order")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<EventResponse> reorderImages(
            @PathVariable Long eventId,
            @Valid @RequestBody EventImageOrderRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(
                eventImageService.reorderImages(eventId, venue.id(), request.imageIds()));
    }

    @DeleteMapping("/{eventId}/images/{imageId}")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<Void> deleteImage(
            @PathVariable Long eventId,
            @PathVariable Long imageId,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        eventImageService.deleteImage(eventId, imageId, venue.id());
        return ResponseEntity.noContent().build();
    }
}
