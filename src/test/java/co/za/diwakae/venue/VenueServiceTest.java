package co.za.diwakae.venue;

import co.za.diwakae.common.exception.ConflictException;
import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.common.exception.ResourceNotFoundException;
import co.za.diwakae.event.VenueSummary;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.event.image.ProcessedVariant;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueProfileRequest;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class VenueServiceTest {

    private static final long ACCOUNT_ID = 1L;
    private static final long PROFILE_ID = 9L;
    private static final long OTHER_ACCOUNT_ID = 2L;

    @Mock
    private VenueProfileRepository venueProfileRepository;

    @Mock
    private VenueImageRepository venueImageRepository;

    @Mock
    private ImageProcessor imageProcessor;

    @Mock
    private ImageStorage imageStorage;

    @Mock
    private MediaUrlBuilder mediaUrlBuilder;

    private VenueService venueService;

    @BeforeEach
    void setUp() {
        venueService = new VenueService(
                venueProfileRepository,
                venueImageRepository,
                imageProcessor,
                imageStorage,
                mediaUrlBuilder,
                new NoOpTransactionManager());
    }

    /** Runs TransactionTemplate callbacks immediately; commit/rollback are no-ops for unit tests. */
    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
        }

        @Override
        public void rollback(TransactionStatus status) {
        }
    }

    private VenueProfile profile() {
        Instant now = Instant.now();
        VenueProfile profile = new VenueProfile(
                ACCOUNT_ID,
                "The Venue",
                "Nomsa",
                "0115550100",
                "1 Main Road",
                "Braamfontein",
                "2001",
                VenueType.LIVE_MUSIC_VENUE,
                "Live music on weekends.",
                now,
                now);
        profile.setId(PROFILE_ID);
        return profile;
    }

    private VenueProfile backfilledProfile() {
        Instant now = Instant.now();
        VenueProfile profile = new VenueProfile(
                ACCOUNT_ID,
                "Backfilled Venue",
                "Backfilled Venue",
                "",
                "",
                "",
                "",
                VenueType.OTHER,
                null,
                now,
                now);
        profile.setId(PROFILE_ID);
        return profile;
    }

    private VenueImage image(long id, String objectKey, short position, int width, int height) {
        VenueImage image = VenueImage.create(profile(), objectKey, position, width, height, Instant.now());
        image.setId(id);
        return image;
    }

    // --------------------------------------------------------------- read

    @Test
    void getProfile_mapsTheProfileAndItsImages() {
        VenueProfile profile = profile();
        VenueImage image = image(8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));
        given(mediaUrlBuilder.url("venues/9/key", 480)).willReturn("/media/venues/9/key-480.jpg");
        given(mediaUrlBuilder.url("venues/9/key", 960)).willReturn("/media/venues/9/key-960.jpg");

        VenueProfileResponse response = venueService.getProfile(ACCOUNT_ID);

        assertThat(response.id()).isEqualTo(PROFILE_ID);
        assertThat(response.venueName()).isEqualTo("The Venue");
        assertThat(response.contactPerson()).isEqualTo("Nomsa");
        assertThat(response.phone()).isEqualTo("0115550100");
        assertThat(response.streetAddress()).isEqualTo("1 Main Road");
        assertThat(response.suburb()).isEqualTo("Braamfontein");
        assertThat(response.postalCode()).isEqualTo("2001");
        assertThat(response.venueType()).isEqualTo("LIVE_MUSIC_VENUE");
        assertThat(response.description()).isEqualTo("Live music on weekends.");
        assertThat(response.images()).hasSize(1);
        assertThat(response.images().getFirst().position()).isEqualTo(1);
        assertThat(response.images().getFirst().variants()).extracting(variant -> variant.size())
                .containsExactly("card", "medium");
    }

    @Test
    void getProfile_throws404WhenThereIsNoProfileRow() {
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.getProfile(ACCOUNT_ID))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------- update

    @Test
    void updateProfile_changesOnlyTheProvidedFields() {
        VenueProfile profile = profile();
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));

        VenueProfileResponse response = venueService.updateProfile(
                ACCOUNT_ID,
                new VenueProfileRequest("Renamed", null, null, null, null, null, null, null));

        assertThat(response.venueName()).isEqualTo("Renamed");
        assertThat(response.contactPerson()).isEqualTo("Nomsa");
        assertThat(response.phone()).isEqualTo("0115550100");
        assertThat(response.streetAddress()).isEqualTo("1 Main Road");
        assertThat(response.suburb()).isEqualTo("Braamfontein");
        assertThat(response.postalCode()).isEqualTo("2001");
        assertThat(response.venueType()).isEqualTo("LIVE_MUSIC_VENUE");
        assertThat(response.description()).isEqualTo("Live music on weekends.");
        assertThat(profile.getUpdatedAt()).isNotNull();
    }

    @Test
    void updateProfile_acceptsVenueTypeOtherAndKeepsBackfilledEmptyStringsEditable() {
        VenueProfile profile = backfilledProfile();
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));

        VenueProfileResponse response = venueService.updateProfile(
                ACCOUNT_ID,
                new VenueProfileRequest(null, null, "0215550100", null, null, null, VenueType.OTHER, null));

        assertThat(response.venueName()).isEqualTo("Backfilled Venue");
        assertThat(response.phone()).isEqualTo("0215550100");
        assertThat(response.streetAddress()).isEmpty();
        assertThat(response.suburb()).isEmpty();
        assertThat(response.postalCode()).isEmpty();
        assertThat(response.venueType()).isEqualTo("OTHER");
    }

    @Test
    void updateProfile_rejectsABlankRequiredField() {
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile()));

        assertThatThrownBy(() -> venueService.updateProfile(
                ACCOUNT_ID,
                new VenueProfileRequest("  ", null, null, null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("venueName");
    }

    @Test
    void updateProfile_rejectsAFieldLongerThanItsColumn() {
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile()));

        assertThatThrownBy(() -> venueService.updateProfile(
                ACCOUNT_ID,
                new VenueProfileRequest(null, null, "x".repeat(65), null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("phone");
    }

    @Test
    void updateProfile_throws404WhenThereIsNoProfileRow() {
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.updateProfile(
                ACCOUNT_ID,
                new VenueProfileRequest("Renamed", null, null, null, null, null, null, null)))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------- images

    @Test
    void addImage_storesUnderVenuesNamespaceAtTheFirstFreePosition() {
        VenueProfile profile = profile();
        profile.getImages().add(image(7L, "venues/9/first", (short) 1, 800, 400));
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));
        given(venueProfileRepository.findByUserIdForUpdate(ACCOUNT_ID)).willReturn(Optional.of(profile));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500, List.of(
                new ProcessedVariant("card", 480, 240, new byte[] {1}),
                new ProcessedVariant("medium", 960, 480, new byte[] {2})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.VENUES, PROFILE_ID, processed.variants()))
                .willReturn("venues/9/new");
        given(venueImageRepository.saveAndFlush(any(VenueImage.class))).willAnswer(invocation -> {
            VenueImage image = invocation.getArgument(0);
            image.setId(9L);
            return image;
        });
        given(mediaUrlBuilder.url("venues/9/new", 480)).willReturn("/media/venues/9/new-480.jpg");
        given(mediaUrlBuilder.url("venues/9/new", 960)).willReturn("/media/venues/9/new-960.jpg");

        VenueImageResponse response = venueService.addImage(ACCOUNT_ID, file);

        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.position()).isEqualTo(2);
        assertThat(response.width()).isEqualTo(1000);
        assertThat(response.height()).isEqualTo(500);
        assertThat(response.variants()).extracting(variant -> variant.size())
                .containsExactly("card", "medium");

        ArgumentCaptor<VenueImage> captor = ArgumentCaptor.forClass(VenueImage.class);
        verify(venueImageRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getObjectKey()).isEqualTo("venues/9/new");
        assertThat(captor.getValue().getPosition()).isEqualTo((short) 2);
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void addImage_throws409WhenTheProfileAlreadyHasThreeImages() {
        VenueProfile profile = profile();
        for (short position = 1; position <= 3; position++) {
            profile.getImages().add(image(position, "venues/9/" + position, position, 800, 600));
        }
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueService.addImage(ACCOUNT_ID, null))
                .isInstanceOf(VenueImageLimitException.class)
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("at most 3 images");

        verify(imageProcessor, never()).process(any());
        verify(imageStorage, never()).store(any(ImageNamespace.class), any(), anyList());
    }

    @Test
    void addImage_deletesWrittenFilesWhenPersistenceFails() {
        VenueProfile profile = profile();
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));
        given(venueProfileRepository.findByUserIdForUpdate(ACCOUNT_ID)).willReturn(Optional.of(profile));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.VENUES, PROFILE_ID, processed.variants()))
                .willReturn("venues/9/new");
        given(venueImageRepository.saveAndFlush(any(VenueImage.class)))
                .willThrow(new RuntimeException("database unavailable"));

        assertThatThrownBy(() -> venueService.addImage(ACCOUNT_ID, file))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage).deleteAll("venues/9/new");
    }

    @Test
    void deleteImage_removesTheRowThenTheFiles() {
        VenueProfile profile = profile();
        VenueImage image = image(8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));

        venueService.deleteImage(ACCOUNT_ID, 8L);

        InOrder order = inOrder(venueImageRepository, imageStorage);
        order.verify(venueImageRepository).delete(image);
        order.verify(venueImageRepository).flush();
        order.verify(imageStorage).deleteAll("venues/9/key");
        assertThat(profile.getImages()).isEmpty();
    }

    @Test
    void deleteImage_doesNotFailTheRequestWhenFileDeletionFails() {
        VenueProfile profile = profile();
        VenueImage image = image(8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));
        willThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .given(imageStorage).deleteAll("venues/9/key");

        assertThatCode(() -> venueService.deleteImage(ACCOUNT_ID, 8L)).doesNotThrowAnyException();

        verify(venueImageRepository).delete(image);
        verify(venueImageRepository).flush();
    }

    @Test
    void deleteImage_throws404ForAnImageThatIsNotOnTheCallersProfile() {
        VenueProfile profile = profile();
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueService.deleteImage(ACCOUNT_ID, 8L))
                .isInstanceOf(VenueImageNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(venueImageRepository, never()).delete(any(VenueImage.class));
        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteImage_throws404WhenTheAccountHasNoProfile() {
        given(venueProfileRepository.findByUserId(ACCOUNT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.deleteImage(ACCOUNT_ID, 8L))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------------------------------------------------------- summaries

    @Test
    void summariesFor_returnsAnEmptyMapForAnEmptyInput() {
        assertThat(venueService.summariesFor(List.of())).isEmpty();
        verify(venueProfileRepository, never()).findByUserIdIn(any());
    }

    @Test
    void summariesFor_mapsTheProfileNameAndPositionOneImageAtCardWidth() {
        VenueProfile profile = profile();
        profile.getImages().add(image(8L, "venues/9/key", (short) 1, 1000, 500));
        given(venueProfileRepository.findByUserIdIn(Set.of(ACCOUNT_ID))).willReturn(List.of(profile));
        given(mediaUrlBuilder.url("venues/9/key", 480)).willReturn("/media/venues/9/key-480.jpg");

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(ACCOUNT_ID));

        assertThat(summaries).containsEntry(
                ACCOUNT_ID, new VenueSummary("The Venue", "/media/venues/9/key-480.jpg"));
    }

    @Test
    void summariesFor_returnsANullImageUrlWhenTheProfileHasNoImage() {
        given(venueProfileRepository.findByUserIdIn(Set.of(ACCOUNT_ID))).willReturn(List.of(profile()));

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(ACCOUNT_ID));

        assertThat(summaries.get(ACCOUNT_ID).name()).isEqualTo("The Venue");
        assertThat(summaries.get(ACCOUNT_ID).imageUrl()).isNull();
        verify(mediaUrlBuilder, never()).url(any(), anyInt());
    }

    @Test
    void summariesFor_omitsAccountsWithoutAProfile() {
        given(venueProfileRepository.findByUserIdIn(Set.of(ACCOUNT_ID, OTHER_ACCOUNT_ID)))
                .willReturn(List.of(profile()));

        Map<Long, VenueSummary> summaries =
                venueService.summariesFor(List.of(ACCOUNT_ID, OTHER_ACCOUNT_ID));

        assertThat(summaries).containsOnlyKeys(ACCOUNT_ID);
    }
}
