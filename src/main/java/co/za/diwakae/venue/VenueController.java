package co.za.diwakae.venue;

import co.za.diwakae.auth.AuthenticatedUser;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueProfileRequest;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The authenticated venue's own profile and images.
 *
 * <p>{@code /api/venues/**} is already VENUE-only in the security chain; the method annotations keep
 * that rule true even if the URL rule changes. The owner is always taken from the authenticated
 * principal, never from the request body.</p>
 */
@RestController
@RequestMapping("/api/venues/me")
public class VenueController {

    private final VenueService venueService;

    public VenueController(VenueService venueService) {
        this.venueService = venueService;
    }

    @GetMapping
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueProfileResponse> getProfile(
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(venueService.getProfile(venue.id()));
    }

    @PatchMapping
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueProfileResponse> updateProfile(
            @Valid @RequestBody VenueProfileRequest request,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(venueService.updateProfile(venue.id(), request));
    }

    @PostMapping(path = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<VenueImageResponse> addImage(
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        return ResponseEntity.ok(venueService.addImage(venue.id(), file));
    }

    @DeleteMapping("/images/{imageId}")
    @PreAuthorize("hasRole('VENUE')")
    public ResponseEntity<Void> deleteImage(
            @PathVariable Long imageId,
            @AuthenticationPrincipal AuthenticatedUser venue) {
        venueService.deleteImage(venue.id(), imageId);
        return ResponseEntity.noContent().build();
    }
}
