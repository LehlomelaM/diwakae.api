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
import co.za.diwakae.venue.dto.VenueCreateRequest;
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

    private VenueImage image(VenueProfile profile, long id, String objectKey, short position,
                             int width, int height) {
        VenueImage image = VenueImage.create(profile, objectKey, position, width, height, Instant.now());
        image.setId(id);
        return image;
    }

    // --------------------------------------------------------------- create

    @Test
    void createProfile_usesTheAccountFromThePrincipalAndSafeDefaults() {
        given(venueProfileRepository.save(any(VenueProfile.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        VenueProfileResponse response = venueService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("New Venue", null, null, null, null, null, null, null));

        assertThat(response.venueName()).isEqualTo("New Venue");
        assertThat(response.contactPerson()).isEqualTo("New Venue");
        assertThat(response.phone()).isEmpty();
        assertThat(response.streetAddress()).isEmpty();
        assertThat(response.suburb()).isEmpty();
        assertThat(response.postalCode()).isEmpty();
        assertThat(response.venueType()).isEqualTo("OTHER");
        assertThat(response.description()).isNull();
        assertThat(response.images()).isEmpty();

        ArgumentCaptor<VenueProfile> captor = ArgumentCaptor.forClass(VenueProfile.class);
        verify(venueProfileRepository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(ACCOUNT_ID);
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void createProfile_createsSeveralVenuesForOneAccount() {
        given(venueProfileRepository.save(any(VenueProfile.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        VenueProfileResponse first = venueService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("First", "Nomsa", "0115550100", "1 Main Road",
                        "Braamfontein", "2001", VenueType.LIVE_MUSIC_VENUE, "One"));
        VenueProfileResponse second = venueService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("Second", null, null, null, null, null, null, null));

        assertThat(first.venueName()).isEqualTo("First");
        assertThat(first.venueType()).isEqualTo("LIVE_MUSIC_VENUE");
        assertThat(second.venueName()).isEqualTo("Second");
        assertThat(second.contactPerson()).isEqualTo("Second");
        verify(venueProfileRepository, org.mockito.Mockito.times(2)).save(any(VenueProfile.class));
    }

    @Test
    void createProfile_rejectsAMissingVenueName() {
        assertThatThrownBy(() -> venueService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest(null, null, null, null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("venueName");

        verify(venueProfileRepository, never()).save(any());
    }

    @Test
    void createProfile_rejectsABlankVenueName() {
        assertThatThrownBy(() -> venueService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("  ", null, null, null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .hasMessageContaining("venueName");
    }

    @Test
    void createProfile_rejectsAFieldLongerThanItsColumn() {
        assertThatThrownBy(() -> venueService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("Venue", null, "x".repeat(65), null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .hasMessageContaining("phone");
    }

    // ---------------------------------------------------------------- read

    @Test
    void getProfiles_returnsEveryVenueOwnedByTheAccount() {
        given(venueProfileRepository.findByUserIdOrderByIdAsc(ACCOUNT_ID))
                .willReturn(List.of(profile(ACCOUNT_ID, PROFILE_ID, "First"),
                        profile(ACCOUNT_ID, SECOND_PROFILE_ID, "Second")));

        List<VenueProfileResponse> profiles = venueService.getProfiles(ACCOUNT_ID);

        assertThat(profiles).extracting(VenueProfileResponse::venueName)
                .containsExactly("First", "Second");
    }

    @Test
    void getPublicProfile_mapsTheVenueAndItsImages() {
        VenueProfile profile = profile();
        VenueImage image = image(profile, 8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findWithImagesById(PROFILE_ID)).willReturn(Optional.of(profile));
        given(mediaUrlBuilder.url("venues/9/key", 480)).willReturn("/media/venues/9/key-480.jpg");
        given(mediaUrlBuilder.url("venues/9/key", 960)).willReturn("/media/venues/9/key-960.jpg");

        VenueProfileResponse response = venueService.getPublicProfile(PROFILE_ID);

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
    void getPublicProfile_throws404WhenThereIsNoVenueRow() {
        given(venueProfileRepository.findWithImagesById(PROFILE_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.getPublicProfile(PROFILE_ID))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------- update

    @Test
    void updateProfile_changesOnlyTheProvidedFields() {
        VenueProfile profile = profile();
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        VenueProfileResponse response = venueService.updateProfile(
                PROFILE_ID,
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
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        VenueProfileResponse response = venueService.updateProfile(
                PROFILE_ID,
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
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile()));

        assertThatThrownBy(() -> venueService.updateProfile(
                PROFILE_ID,
                ACCOUNT_ID,
                new VenueProfileRequest("  ", null, null, null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("venueName");
    }

    @Test
    void updateProfile_rejectsAFieldLongerThanItsColumn() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile()));

        assertThatThrownBy(() -> venueService.updateProfile(
                PROFILE_ID,
                ACCOUNT_ID,
                new VenueProfileRequest(null, null, "x".repeat(65), null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("phone");
    }

    @Test
    void updateProfile_throws404ForAnotherAccountsVenue() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.updateProfile(
                PROFILE_ID,
                OTHER_ACCOUNT_ID,
                new VenueProfileRequest("Renamed", null, null, null, null, null, null, null)))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------- images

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

        VenueImageResponse response = venueService.addImage(PROFILE_ID, ACCOUNT_ID, file);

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

        assertThatThrownBy(() -> venueService.addImage(PROFILE_ID, ACCOUNT_ID, null))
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

        assertThatThrownBy(() -> venueService.addImage(PROFILE_ID, OTHER_ACCOUNT_ID, null))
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

        assertThatThrownBy(() -> venueService.addImage(PROFILE_ID, ACCOUNT_ID, file))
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
                .willThrow(new RuntimeException("database unavailable"));

        assertThatThrownBy(() -> venueService.addImage(PROFILE_ID, ACCOUNT_ID, file))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage).deleteAll("venues/9/new");
    }

    @Test
    void deleteImage_removesTheRowThenTheFiles() {
        VenueProfile profile = profile();
        VenueImage image = image(profile, 8L, "venues/9/key", (short) 1, 1000, 500);
        profile.getImages().add(image);
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        venueService.deleteImage(PROFILE_ID, 8L, ACCOUNT_ID);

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

        assertThatCode(() -> venueService.deleteImage(PROFILE_ID, 8L, ACCOUNT_ID))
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

        venueService.deleteImage(PROFILE_ID, 9L, ACCOUNT_ID);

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

        venueService.deleteImage(PROFILE_ID, 8L, ACCOUNT_ID);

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
                venueService.reorderImages(PROFILE_ID, ACCOUNT_ID, List.of(10L, 8L, 9L));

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

        assertThatThrownBy(() -> venueService.reorderImages(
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

        assertThatThrownBy(() -> venueService.reorderImages(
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

        assertThatThrownBy(() -> venueService.reorderImages(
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

        assertThatThrownBy(() -> venueService.reorderImages(PROFILE_ID, ACCOUNT_ID, List.of()))
                .isInstanceOf(InvalidVenueImageOrderException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void reorderImages_throws404ForAnotherAccountsVenue() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.reorderImages(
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

        assertThatThrownBy(() -> venueService.deleteImage(SECOND_PROFILE_ID, 8L, ACCOUNT_ID))
                .isInstanceOf(VenueImageNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(venueImageRepository, never()).delete(any(VenueImage.class));
        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteImage_throws404ForAnotherAccountsVenue() {
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> venueService.deleteImage(PROFILE_ID, 8L, OTHER_ACCOUNT_ID))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);

        verify(imageStorage, never()).deleteAll(any());
    }

    // ---------------------------------------------------------- summaries

    @Test
    void summariesFor_returnsAnEmptyMapForAnEmptyInput() {
        assertThat(venueService.summariesFor(List.of())).isEmpty();
        verify(venueProfileRepository, never()).findByIdIn(any());
    }

    @Test
    void summariesFor_mapsTheProfileNameAndPositionOneImageAtCardWidth() {
        VenueProfile profile = profile();
        profile.getImages().add(image(profile, 8L, "venues/9/key", (short) 1, 1000, 500));
        given(venueProfileRepository.findByIdIn(Set.of(PROFILE_ID))).willReturn(List.of(profile));
        given(mediaUrlBuilder.url("venues/9/key", 480)).willReturn("/media/venues/9/key-480.jpg");

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(PROFILE_ID));

        assertThat(summaries).containsEntry(
                PROFILE_ID, new VenueSummary("The Venue", "/media/venues/9/key-480.jpg"));
    }

    @Test
    void summariesFor_returnsANullImageUrlWhenTheProfileHasNoImage() {
        given(venueProfileRepository.findByIdIn(Set.of(PROFILE_ID))).willReturn(List.of(profile()));

        Map<Long, VenueSummary> summaries = venueService.summariesFor(List.of(PROFILE_ID));

        assertThat(summaries.get(PROFILE_ID).name()).isEqualTo("The Venue");
        assertThat(summaries.get(PROFILE_ID).imageUrl()).isNull();
        verify(mediaUrlBuilder, never()).url(any(), anyInt());
    }

    @Test
    void summariesFor_isKeyedByProfileIdAndOmitsMissingProfiles() {
        given(venueProfileRepository.findByIdIn(Set.of(PROFILE_ID, SECOND_PROFILE_ID)))
                .willReturn(List.of(profile()));

        Map<Long, VenueSummary> summaries =
                venueService.summariesFor(List.of(PROFILE_ID, SECOND_PROFILE_ID));

        assertThat(summaries).containsOnlyKeys(PROFILE_ID);
    }

    // ---------------------------------------------------------- ownership

    @Test
    void isOwnedBy_trueOnlyForTheAccountsOwnVenue() {
        given(venueProfileRepository.existsByIdAndUserId(PROFILE_ID, ACCOUNT_ID)).willReturn(true);
        given(venueProfileRepository.existsByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThat(venueService.isOwnedBy(PROFILE_ID, ACCOUNT_ID)).isTrue();
        assertThat(venueService.isOwnedBy(PROFILE_ID, OTHER_ACCOUNT_ID)).isFalse();
        assertThat(venueService.isOwnedBy(null, ACCOUNT_ID)).isFalse();
        assertThat(venueService.isOwnedBy(PROFILE_ID, null)).isFalse();
    }
}
