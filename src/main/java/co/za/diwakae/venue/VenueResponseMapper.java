package co.za.diwakae.venue;

import co.za.diwakae.event.image.ImageVariantPolicy;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueImageVariantResponse;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Maps the venue entities to their public-safe response records.
 *
 * <p>Both the profile service and the image service need the same mapping, so this collaborator
 * keeps the entity-to-record rules in one place. It never exposes the owning account id, email or
 * password hash.</p>
 */
@Component
class VenueResponseMapper {

    private final MediaUrlBuilder mediaUrlBuilder;

    VenueResponseMapper(MediaUrlBuilder mediaUrlBuilder) {
        this.mediaUrlBuilder = Objects.requireNonNull(mediaUrlBuilder, "mediaUrlBuilder");
    }

    VenueProfileResponse toResponse(VenueProfile profile) {
        Objects.requireNonNull(profile, "profile");
        List<VenueImageResponse> images = profile.getImages().stream()
                .sorted(Comparator.comparingInt(VenueImage::getPosition))
                .map(this::toImageResponse)
                .toList();
        return new VenueProfileResponse(
                profile.getId(),
                profile.getVenueName(),
                profile.getContactPerson(),
                profile.getPhone(),
                profile.getStreetAddress(),
                profile.getSuburb(),
                profile.getPostalCode(),
                profile.getVenueType().name(),
                profile.getDescription(),
                images);
    }

    VenueImageResponse toImageResponse(VenueImage image) {
        Objects.requireNonNull(image, "image");
        List<VenueImageVariantResponse> variants =
                ImageVariantPolicy.specs(image.getWidth(), image.getHeight()).stream()
                        .map(spec -> new VenueImageVariantResponse(
                                spec.size(),
                                mediaUrlBuilder.url(image.getObjectKey(), spec.width()),
                                spec.width(),
                                spec.height()))
                        .toList();
        return new VenueImageResponse(
                image.getId(),
                image.getPosition(),
                image.getWidth(),
                image.getHeight(),
                variants);
    }

    /**
     * The card-width URL of the position-1 image. The card variant width comes from the variant
     * policy, because a source narrower than 480 px is stored at its own width and a hard-coded
     * 480 would point at a file that was never written.
     */
    Optional<String> cardImageUrl(VenueProfile profile) {
        Objects.requireNonNull(profile, "profile");
        return profile.getImages().stream()
                .filter(image -> image.getPosition() == VenueImage.MIN_POSITION)
                .findFirst()
                .map(image -> {
                    int cardWidth = ImageVariantPolicy.specs(image.getWidth(), image.getHeight())
                            .getFirst()
                            .width();
                    return mediaUrlBuilder.url(image.getObjectKey(), cardWidth);
                });
    }
}
