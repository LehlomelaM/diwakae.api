package co.za.diwakae.venue;

import co.za.diwakae.common.exception.ConflictException;
import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.common.exception.ResourceNotFoundException;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.event.image.ProcessedVariant;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class VenueImageServiceTest {

    private static final long ACCOUNT_ID = 1L;
    private static final long PROFILE_ID = 9L;
    private static final long SECOND_PROFILE_ID = 10L;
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

    private VenueImageService venueImageService;

    @BeforeEach
    void setUp() {
        venueImageService = new VenueImageService(
                venueProfileRepository,
                venueImageRepository,
                imageProcessor,
                imageStorage,
                new VenueResponseMapper(mediaUrlBuilder),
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
        return profile(ACCOUNT_ID, PROFILE_ID, "The Venue");
    }

    private VenueProfile profile(long accountId, long profileId, String name) {
        Instant now = Instant.now();
        VenueProfile profile = new VenueProfile(
                accountId,
                name,
                "Nomsa",
                "0115550100",
                "1 Main Road",
                "Braamfontein",
                "2001",
                VenueType.LIVE_MUSIC_VENUE,
                "Live music on weekends.",
                now,
                now);
        profile.setId(profileId);
        return profile;
    }

    private VenueImage image(VenueProfile profile, long id, String objectKey, short position,
                             int width, int height) {
        VenueImage image = VenueImage.create(profile, objectKey, position, width, height, Instant.now());
        image.setId(id);
        return image;
    }

    @Test
    void addImage_storesUnderTheVenueNamespaceAtTheFirstFreePosition() {
        VenueProfile profile = profile();
        profile.getImages().add(image(profile, 7L, "venues/9/first", (short) 1, 800, 400));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));
        given(venueProfileRepository.findByIdForUpdate(PROFILE_ID)).willReturn(Optional.of(profile));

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

        VenueImageResponse response = venueImageService.addImage(PROFILE_ID, ACCOUNT_ID, file);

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
    void addImage_throws409WhenThatVenueAlreadyHasThreeImages() {
        VenueProfile profile = profile();
        for (short position = 1; position <= 3; position++) {
            profile.getImages().add(image(profile, position, "venues/9/" + position, position, 800, 600));
        }
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueImageService.addImage(PROFILE_ID, ACCOUNT_ID, null))
                .isInstanceOf(VenueImageLimitException.class)
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("at most 3 images");

        verify(imageProcessor, never()).process(any());
        verify(imageStorage, never()).store(any(ImageNamespace.class), any(), anyList());
    }

    @Test
    void addImage_throws404ForAnotherAccountsVenueBeforeProcessing() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> venueImageService.addImage(PROFILE_ID, OTHER_ACCOUNT_ID, null))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(imageProcessor, never()).process(any());
    }

    @Test
    void addImage_deletesWrittenFilesWhenTheLockedOwnershipCheckFails() {
        VenueProfile ownedCheck = profile();
        VenueProfile foreign = profile(OTHER_ACCOUNT_ID, PROFILE_ID, "Foreign Venue");
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(ownedCheck));
        given(venueProfileRepository.findByIdForUpdate(PROFILE_ID)).willReturn(Optional.of(foreign));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.VENUES, PROFILE_ID, processed.variants()))
                .willReturn("venues/9/new");

        assertThatThrownBy(() -> venueImageService.addImage(PROFILE_ID, ACCOUNT_ID, file))
                .isInstanceOf(VenueProfileNotFoundException.class);

        verify(imageStorage).deleteAll("venues/9/new");
        verify(venueImageRepository, never()).saveAndFlush(any(VenueImage.class));
    }

    @Test
    void addImage_deletesWrittenFilesWhenPersistenceFails() {
        VenueProfile profile = profile();
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));
        given(venueProfileRepository.findByIdForUpdate(PROFILE_ID)).willReturn(Optional.of(profile));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.VENUES, PROFILE_ID, processed.variants()))
                .willReturn("venues/9/new");
        given(venueImageRepository.saveAndFlush(any(VenueImage.class)))
                .willThrow(new DataIntegrityViolationException("duplicate position"));

        assertThatThrownBy(() -> venueImageService.addImage(PROFILE_ID, ACCOUNT_ID, file))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessage("duplicate position");

        verify(imageStorage).deleteAll("venues/9/new");
    }

    @Test
    void addImage_deletesWrittenFilesWhenTheLockedSlotCheckFindsTheVenueFull() {
        VenueProfile firstCheck = profile();
        VenueProfile locked = profile();
        for (short position = 1; position <= 3; position++) {
            locked.getImages().add(image(locked, position, "venues/9/" + position, position, 800, 600));
        }
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(firstCheck));
        given(venueProfileRepository.findByIdForUpdate(PROFILE_ID)).willReturn(Optional.of(locked));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.VENUES, PROFILE_ID, processed.variants()))
                .willReturn("venues/9/new");

        assertThatThrownBy(() -> venueImageService.addImage(PROFILE_ID, ACCOUNT_ID, file))
                .isInstanceOf(VenueImageLimitException.class);

        verify(imageStorage).deleteAll("venues/9/new");
    }

    @Test
    void deleteImage_removesTheRowThenTheFiles() {
        VenueProfile profile = profile();
        VenueImage image = image(profile, 8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        venueImageService.deleteImage(PROFILE_ID, 8L, ACCOUNT_ID);

        InOrder order = inOrder(venueImageRepository, imageStorage);
        order.verify(venueImageRepository).delete(image);
        order.verify(venueImageRepository).flush();
        order.verify(imageStorage).deleteAll("venues/9/key");
        assertThat(profile.getImages()).isEmpty();
    }

    @Test
    void deleteImage_doesNotFailTheRequestWhenFileDeletionFails() {
        VenueProfile profile = profile();
        VenueImage image = image(profile, 8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));
        willThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .given(imageStorage).deleteAll("venues/9/key");

        assertThatCode(() -> venueImageService.deleteImage(PROFILE_ID, 8L, ACCOUNT_ID))
                .doesNotThrowAnyException();

        verify(venueImageRepository).delete(image);
        verify(venueImageRepository).flush();
    }

    @Test
    void deleteImage_fromTheMiddleRenumbersTheRemainingImagesWithoutAGap() {
        VenueProfile profile = profile();
        VenueImage first = image(profile, 8L, "venues/9/first", (short) 1, 1000, 500);
        VenueImage second = image(profile, 9L, "venues/9/second", (short) 2, 1000, 500);
        VenueImage third = image(profile, 10L, "venues/9/third", (short) 3, 1000, 500);
        profile.getImages().addAll(List.of(first, second, third));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        venueImageService.deleteImage(PROFILE_ID, 9L, ACCOUNT_ID);

        assertThat(profile.getImages()).extracting(VenueImage::getPosition)
                .containsExactly((short) 1, (short) 2);
        assertThat(first.getPosition()).isEqualTo((short) 1);
        assertThat(third.getPosition()).isEqualTo((short) 2);
        verify(venueImageRepository).saveAndFlush(third);
    }

    @Test
    void deleteImage_ofPositionOnePromotesTheNextImageToTheCover() {
        VenueProfile profile = profile();
        VenueImage first = image(profile, 8L, "venues/9/first", (short) 1, 1000, 500);
        VenueImage second = image(profile, 9L, "venues/9/second", (short) 2, 1000, 500);
        VenueImage third = image(profile, 10L, "venues/9/third", (short) 3, 1000, 500);
        profile.getImages().addAll(List.of(first, second, third));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        venueImageService.deleteImage(PROFILE_ID, 8L, ACCOUNT_ID);

        assertThat(second.getPosition()).isEqualTo((short) 1);
        assertThat(third.getPosition()).isEqualTo((short) 2);
    }

    @Test
    void reorderImages_appliesTheExactRequestedOrder() {
        VenueProfile profile = profile();
        VenueImage first = image(profile, 8L, "venues/9/first", (short) 1, 1000, 500);
        VenueImage second = image(profile, 9L, "venues/9/second", (short) 2, 1000, 500);
        VenueImage third = image(profile, 10L, "venues/9/third", (short) 3, 1000, 500);
        profile.getImages().addAll(List.of(first, second, third));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        VenueProfile reordered = profile();
        reordered.getImages().addAll(List.of(
                image(reordered, 10L, "venues/9/third", (short) 1, 1000, 500),
                image(reordered, 8L, "venues/9/first", (short) 2, 1000, 500),
                image(reordered, 9L, "venues/9/second", (short) 3, 1000, 500)));
        given(venueProfileRepository.findWithImagesById(PROFILE_ID))
                .willReturn(Optional.of(reordered));

        VenueProfileResponse response =
                venueImageService.reorderImages(PROFILE_ID, ACCOUNT_ID, List.of(10L, 8L, 9L));

        assertThat(response.images()).extracting(image -> image.id())
                .containsExactly(10L, 8L, 9L);
        assertThat(response.images()).extracting(image -> image.position())
                .containsExactly(1, 2, 3);
        verify(venueImageRepository).deleteAllByVenueId(PROFILE_ID);
        verify(venueImageRepository).insertWithId(
                10L, PROFILE_ID, "venues/9/third", (short) 1, 1000, 500, third.getCreatedAt());
        verify(venueImageRepository).insertWithId(
                8L, PROFILE_ID, "venues/9/first", (short) 2, 1000, 500, first.getCreatedAt());
        verify(venueImageRepository).insertWithId(
                9L, PROFILE_ID, "venues/9/second", (short) 3, 1000, 500, second.getCreatedAt());
    }

    @Test
    void reorderImages_rejectsDuplicates() {
        VenueProfile profile = profile();
        profile.getImages().addAll(List.of(
                image(profile, 8L, "venues/9/first", (short) 1, 1000, 500),
                image(profile, 9L, "venues/9/second", (short) 2, 1000, 500)));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueImageService.reorderImages(
                PROFILE_ID, ACCOUNT_ID, List.of(8L, 8L)))
                .isInstanceOf(InvalidVenueImageOrderException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("duplicates");

        verify(venueImageRepository, never()).deleteAllByVenueId(any());
    }

    @Test
    void reorderImages_rejectsTheWrongCount() {
        VenueProfile profile = profile();
        profile.getImages().addAll(List.of(
                image(profile, 8L, "venues/9/first", (short) 1, 1000, 500),
                image(profile, 9L, "venues/9/second", (short) 2, 1000, 500)));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueImageService.reorderImages(
                PROFILE_ID, ACCOUNT_ID, List.of(8L)))
                .isInstanceOf(InvalidVenueImageOrderException.class)
                .hasMessageContaining("exactly");
    }

    @Test
    void reorderImages_rejectsAnIdFromAnotherVenue() {
        VenueProfile profile = profile();
        profile.getImages().addAll(List.of(
                image(profile, 8L, "venues/9/first", (short) 1, 1000, 500),
                image(profile, 9L, "venues/9/second", (short) 2, 1000, 500)));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueImageService.reorderImages(
                PROFILE_ID, ACCOUNT_ID, List.of(8L, 99L)))
                .isInstanceOf(InvalidVenueImageOrderException.class)
                .hasMessageContaining("this venue");
    }

    @Test
    void reorderImages_rejectsAnEmptyList() {
        VenueProfile profile = profile();
        profile.getImages().add(image(profile, 8L, "venues/9/first", (short) 1, 1000, 500));
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueImageService.reorderImages(PROFILE_ID, ACCOUNT_ID, List.of()))
                .isInstanceOf(InvalidVenueImageOrderException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void reorderImages_throws404ForAnotherAccountsVenue() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> venueImageService.reorderImages(
                PROFILE_ID, OTHER_ACCOUNT_ID, List.of(8L)))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(venueImageRepository, never()).deleteAllByVenueId(any());
    }

    @Test
    void deleteImage_throws404ForAnImageOnAnotherVenueOfTheSameAccount() {
        VenueProfile profile = profile(ACCOUNT_ID, SECOND_PROFILE_ID, "Other Venue");
        given(venueProfileRepository.findByIdAndUserId(SECOND_PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        assertThatThrownBy(() -> venueImageService.deleteImage(SECOND_PROFILE_ID, 8L, ACCOUNT_ID))
                .isInstanceOf(VenueImageNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(venueImageRepository, never()).delete(any(VenueImage.class));
        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteImage_throws404ForAnotherAccountsVenue() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> venueImageService.deleteImage(PROFILE_ID, 8L, OTHER_ACCOUNT_ID))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(imageStorage, never()).deleteAll(any());
    }
}
