package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.event.image.ProcessedVariant;
import co.za.diwakae.genre.Genre;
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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EventImageServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventImageRepository eventImageRepository;

    @Mock
    private ImageProcessor imageProcessor;

    @Mock
    private ImageStorage imageStorage;

    @Mock
    private VenueSummaryProvider venueSummaryProvider;

    @Mock
    private MediaUrlBuilder mediaUrlBuilder;

    private EventImageService eventImageService;

    private static final long VENUE_PROFILE_ID = 500L;
    private static final long VENUE_ID = 1L;
    private static final long OTHER_ACCOUNT_ID = 99L;
    private static final long EVENT_ID = 42L;

    @BeforeEach
    void setUp() {
        eventImageService = new EventImageService(
                eventRepository, eventImageRepository, imageProcessor, imageStorage,
                new EventAccess(Optional.of(venueSummaryProvider)),
                new EventResponseMapper(Optional.of(venueSummaryProvider), mediaUrlBuilder),
                new NoOpTransactionManager());

        lenient().when(venueSummaryProvider.isOwnedBy(anyLong(), anyLong())).thenReturn(true);
    }

    /** Runs TransactionTemplate callbacks immediately; commit/rollback are no-ops for unit tests. */
    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus transactionStatus) {
        }

        @Override
        public void rollback(TransactionStatus transactionStatus) {
        }
    }

    private City city() {
        return City.builder().id(7L).name("Cape Town").build();
    }

    private Event event() {
        return Event.builder()
                .id(EVENT_ID)
                .venueProfileId(VENUE_PROFILE_ID)
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.now(ZoneOffset.ofHours(2)).plusDays(10))
                .build();
    }

    private Event withGenre(Event event) {
        event.getGenres().add(EventGenre.builder()
                .event(event)
                .genre(Genre.builder().id(1L).name("Amapiano").build())
                .position(1)
                .build());
        return event;
    }

    private static EventImage image(Event event, Long id, String objectKey) {
        return image(event, id, objectKey, (short) 1);
    }

    private static EventImage image(Event event, Long id, String objectKey, short position) {
        return EventImage.builder()
                .id(id)
                .event(event)
                .objectKey(objectKey)
                .position(position)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build();
    }

    private static MultipartFile photo() {
        return new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg",
                "image-bytes".getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- upload

    @Test
    void addImage_storesVariantsPersistsFirstFreePositionAndMapsResponse() {
        Event event = event();
        event.getImages().add(image(event, 7L, "events/42/first"));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findWithImagesByIdForUpdate(EVENT_ID)).willReturn(Optional.of(event));

        MultipartFile file = photo();
        ProcessedImage processed = new ProcessedImage(1000, 500, List.of(
                new ProcessedVariant("card", 480, 240, new byte[] {1}),
                new ProcessedVariant("medium", 960, 480, new byte[] {2})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.EVENTS, EVENT_ID, processed.variants()))
                .willReturn("events/42/new");
        given(eventImageRepository.saveAndFlush(any(EventImage.class))).willAnswer(invocation -> {
            EventImage saved = invocation.getArgument(0);
            saved.setId(9L);
            return saved;
        });
        given(mediaUrlBuilder.url("events/42/new", 480))
                .willReturn("/media/events/42/new-480.jpg");
        given(mediaUrlBuilder.url("events/42/new", 960))
                .willReturn("/media/events/42/new-960.jpg");

        EventImageResponse response = eventImageService.addImage(EVENT_ID, file, VENUE_ID);

        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.position()).isEqualTo(2);
        assertThat(response.width()).isEqualTo(1000);
        assertThat(response.height()).isEqualTo(500);
        assertThat(response.variants()).extracting(variant -> variant.size())
                .containsExactly("card", "medium");

        ArgumentCaptor<EventImage> captor = ArgumentCaptor.forClass(EventImage.class);
        verify(eventImageRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getObjectKey()).isEqualTo("events/42/new");
        assertThat(captor.getValue().getPosition()).isEqualTo((short) 2);
        assertThat(captor.getValue().getWidth()).isEqualTo(1000);
        assertThat(captor.getValue().getHeight()).isEqualTo(500);
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void addImage_throws404WhenEventDoesNotExist() {
        given(eventRepository.findWithImagesById(404L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventImageService.addImage(404L, null, VENUE_ID))
                .isInstanceOf(EventNotFoundException.class);

        verify(imageProcessor, never()).process(any(MultipartFile.class));
    }

    @Test
    void addImage_throws403WhenTheAccountDoesNotOwnTheEvent() {
        Event event = event();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventImageService.addImage(EVENT_ID, null, OTHER_ACCOUNT_ID))
                .isInstanceOf(EventForbiddenException.class);

        verify(imageProcessor, never()).process(any(MultipartFile.class));
    }

    @Test
    void addImage_throws400WhenEventAlreadyHasThreeImages() {
        Event event = event();
        for (short position = 1; position <= 3; position++) {
            event.getImages().add(image(event, (long) position, "events/42/" + position, position));
        }
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventImageService.addImage(EVENT_ID, null, VENUE_ID))
                .isInstanceOf(EventImageLimitException.class)
                .hasMessageContaining("at most 3 images");

        verify(imageProcessor, never()).process(any(MultipartFile.class));
        verify(imageStorage, never()).store(any(ImageNamespace.class), anyLong(), anyList());
    }

    @Test
    void addImage_deletesWrittenFilesWhenPersistenceFails() {
        Event event = event();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findWithImagesByIdForUpdate(EVENT_ID)).willReturn(Optional.of(event));

        MultipartFile file = photo();
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.EVENTS, EVENT_ID, processed.variants()))
                .willReturn("events/42/new");
        given(eventImageRepository.saveAndFlush(any(EventImage.class)))
                .willThrow(new RuntimeException("database unavailable"));

        assertThatThrownBy(() -> eventImageService.addImage(EVENT_ID, file, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage).deleteAll("events/42/new");
    }

    @Test
    void addImage_deletesWrittenFilesWhenTheLockedRecheckFindsNoFreeSlot() {
        Event event = event();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        MultipartFile file = photo();
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.EVENTS, EVENT_ID, processed.variants()))
                .willReturn("events/42/new");

        // Another upload filled all three positions while phase 2 was running.
        Event lockedEvent = event();
        for (short position = 1; position <= 3; position++) {
            lockedEvent.getImages().add(
                    image(lockedEvent, (long) position, "events/42/" + position, position));
        }
        given(eventRepository.findWithImagesByIdForUpdate(EVENT_ID))
                .willReturn(Optional.of(lockedEvent));

        assertThatThrownBy(() -> eventImageService.addImage(EVENT_ID, file, VENUE_ID))
                .isInstanceOf(EventImageLimitException.class)
                .hasMessageContaining("at most 3 images");

        verify(imageStorage).deleteAll("events/42/new");
    }

    // ---------------------------------------------------------------- delete

    @Test
    void deleteImage_removesTheRowAndAllVariantFiles() {
        Event event = event();
        EventImage image = image(event, 8L, "events/42/key");
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventImageService.deleteImage(EVENT_ID, 8L, VENUE_ID);

        InOrder order = inOrder(eventImageRepository, imageStorage);
        order.verify(eventImageRepository).delete(image);
        order.verify(eventImageRepository).flush();
        order.verify(imageStorage).deleteAll("events/42/key");
        assertThat(event.getImages()).isEmpty();
    }

    @Test
    void deleteImage_fromTheMiddleRenumbersTheRemainingImagesWithoutAGap() {
        Event event = event();
        EventImage first = image(event, 8L, "events/42/first", (short) 1);
        EventImage second = image(event, 9L, "events/42/second", (short) 2);
        EventImage third = image(event, 10L, "events/42/third", (short) 3);
        event.getImages().addAll(List.of(first, second, third));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventImageService.deleteImage(EVENT_ID, 9L, VENUE_ID);

        assertThat(event.getImages()).extracting(EventImage::getPosition)
                .containsExactly((short) 1, (short) 2);
        assertThat(first.getPosition()).isEqualTo((short) 1);
        assertThat(third.getPosition()).isEqualTo((short) 2);
        verify(eventImageRepository).saveAndFlush(third);
    }

    @Test
    void deleteImage_ofPositionOnePromotesTheNextImageToTheCover() {
        Event event = event();
        EventImage first = image(event, 8L, "events/42/first", (short) 1);
        EventImage second = image(event, 9L, "events/42/second", (short) 2);
        EventImage third = image(event, 10L, "events/42/third", (short) 3);
        event.getImages().addAll(List.of(first, second, third));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventImageService.deleteImage(EVENT_ID, 8L, VENUE_ID);

        assertThat(second.getPosition()).isEqualTo((short) 1);
        assertThat(third.getPosition()).isEqualTo((short) 2);
    }

    @Test
    void deleteImage_doesNotDeleteFilesWhenTheDatabaseDeleteFails() {
        Event event = event();
        EventImage image = image(event, 8L, "events/42/key");
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        willThrow(new RuntimeException("database unavailable")).given(eventImageRepository).flush();

        assertThatThrownBy(() -> eventImageService.deleteImage(EVENT_ID, 8L, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage, never()).deleteAll(anyString());
    }

    @Test
    void deleteImage_doesNotFailTheRequestWhenFileDeletionFails() {
        Event event = event();
        EventImage image = image(event, 8L, "events/42/key");
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        willThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .given(imageStorage).deleteAll("events/42/key");

        assertThatCode(() -> eventImageService.deleteImage(EVENT_ID, 8L, VENUE_ID))
                .doesNotThrowAnyException();

        verify(eventImageRepository).delete(image);
        verify(eventImageRepository).flush();
        verify(imageStorage).deleteAll("events/42/key");
    }

    @Test
    void deleteImage_throws404WhenImageDoesNotBelongToTheEvent() {
        Event event = event();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventImageService.deleteImage(EVENT_ID, 8L, VENUE_ID))
                .isInstanceOf(EventImageNotFoundException.class);

        verify(eventImageRepository, never()).delete(any(EventImage.class));
        verify(imageStorage, never()).deleteAll(anyString());
    }

    // --------------------------------------------------------------- reorder

    @Test
    void reorderImages_appliesTheExactRequestedOrder() {
        Event event = withGenre(event());
        EventImage first = image(event, 8L, "events/42/first", (short) 1);
        EventImage second = image(event, 9L, "events/42/second", (short) 2);
        EventImage third = image(event, 10L, "events/42/third", (short) 3);
        event.getImages().addAll(List.of(first, second, third));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        Event reordered = withGenre(event());
        reordered.getImages().addAll(List.of(
                image(reordered, 10L, "events/42/third", (short) 1),
                image(reordered, 8L, "events/42/first", (short) 2),
                image(reordered, 9L, "events/42/second", (short) 3)));
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(reordered));

        EventResponse response =
                eventImageService.reorderImages(EVENT_ID, VENUE_ID, List.of(10L, 8L, 9L));

        assertThat(response.images()).extracting(EventImageResponse::id)
                .containsExactly(10L, 8L, 9L);
        assertThat(response.images()).extracting(EventImageResponse::position)
                .containsExactly(1, 2, 3);
        verify(eventImageRepository).deleteAllByEventId(EVENT_ID);
        verify(eventImageRepository).insertWithId(
                10L, EVENT_ID, "events/42/third", (short) 1, 1000, 500, third.getCreatedAt());
        verify(eventImageRepository).insertWithId(
                8L, EVENT_ID, "events/42/first", (short) 2, 1000, 500, first.getCreatedAt());
        verify(eventImageRepository).insertWithId(
                9L, EVENT_ID, "events/42/second", (short) 3, 1000, 500, second.getCreatedAt());
    }

    @Test
    void reorderImages_rejectsDuplicates() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventImageService.reorderImages(
                EVENT_ID, VENUE_ID, List.of(8L, 8L)))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("duplicates");

        verify(eventImageRepository, never()).deleteAllByEventId(anyLong());
    }

    @Test
    void reorderImages_rejectsTheWrongCount() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventImageService.reorderImages(
                EVENT_ID, VENUE_ID, List.of(8L)))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("exactly");
    }

    @Test
    void reorderImages_rejectsAnIdFromAnotherEvent() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventImageService.reorderImages(
                EVENT_ID, VENUE_ID, List.of(8L, 99L)))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("this event");
    }

    @Test
    void reorderImages_rejectsAnEmptyList() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/first", (short) 1));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventImageService.reorderImages(
                EVENT_ID, VENUE_ID, List.of()))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void reorderImages_throws404ForAnotherAccountsEvent() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/first", (short) 1));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventImageService.reorderImages(
                EVENT_ID, OTHER_ACCOUNT_ID, List.of(8L)))
                .isInstanceOf(EventNotFoundException.class);

        verify(eventImageRepository, never()).deleteAllByEventId(anyLong());
    }

    @Test
    void reorderImages_allowsANoOpOrder() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        EventResponse response =
                eventImageService.reorderImages(EVENT_ID, VENUE_ID, List.of(8L, 9L));

        assertThat(response.images()).extracting(EventImageResponse::id)
                .containsExactly(8L, 9L);
        verify(eventImageRepository, never()).deleteAllByEventId(anyLong());
    }

    @Test
    void removeStoredFiles_doesNotFailWhenStorageCannotDelete() {
        willThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .given(imageStorage).deleteAll("events/42/key");

        assertThatCode(() -> eventImageService.removeStoredFiles(List.of("events/42/key")))
                .doesNotThrowAnyException();

        verify(imageStorage).deleteAll("events/42/key");
    }
}
