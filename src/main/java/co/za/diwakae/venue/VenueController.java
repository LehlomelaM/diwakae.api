package co.za.diwakae.venue;

import co.za.diwakae.auth.AuthenticatedUser;
import co.za.diwakae.venue.dto.VenueCreateRequest;
import co.za.diwakae.venue.dto.VenueImageOrderRequest;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueProfileRequest;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Objects;

/**
 * Venue pages owned by the authenticated account, plus the public read of any venue page.
 *
 * <p>The owner is always taken from the authenticated principal, never from the request body.
 * Owner-scoped routes answer 404 for another account's venue, so the endpoint never confirms that a
 * page the caller cannot change exists.</p>
 */
@RestController
@RequestMapping("/api/venues")
public class VenueController {

    private final VenueProfileService venueProfileService;
    private final VenueImageService venueImageService;

    public VenueController(VenueProfileService venueProfileService,
                           VenueImageService venueImageService) {
        this.venueProfileService = Objects.requireNonNull(
                venueProfileService, "venueProfileService");
        this.venueImageService = Objects.requireNonNull(venueImageService, "venueImageService");
    }

    @PostMapping
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueProfileResponse> createVenue(
            @Valid @RequestBody VenueCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        VenueProfileResponse created = venueProfileService.createProfile(venue.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<List<VenueProfileResponse>> getMyVenues(
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(venueProfileService.getProfiles(venue.id()));
    }

    @GetMapping("/{venueId}")
    public ResponseEntity<VenueProfileResponse> getPublicVenue(@PathVariable Long venueId) {
        return ResponseEntity.ok(venueProfileService.getPublicProfile(venueId));
    }

    @PatchMapping("/{venueId}")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueProfileResponse> updateVenue(
            @PathVariable Long venueId,
            @Valid @RequestBody VenueProfileRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(venueProfileService.updateProfile(venueId, venue.id(), request));
    }

    @PostMapping(path = "/{venueId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueImageResponse> addImage(
            @PathVariable Long venueId,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        VenueImageResponse image = venueImageService.addImage(venueId, venue.id(), file);
        return ResponseEntity.status(HttpStatus.CREATED).body(image);
    }

    @PutMapping("/{venueId}/images/order")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueProfileResponse> reorderImages(
            @PathVariable Long venueId,
            @Valid @RequestBody VenueImageOrderRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(
                venueImageService.reorderImages(venueId, venue.id(), request.imageIds()));
    }

    @DeleteMapping("/{venueId}/images/{imageId}")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<Void> deleteImage(
            @PathVariable Long venueId,
            @PathVariable Long imageId,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        venueImageService.deleteImage(venueId, imageId, venue.id());
        return ResponseEntity.noContent().build();
    }
}
