package co.za.diwakae.venue;

import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.common.exception.ResourceNotFoundException;
import co.za.diwakae.event.VenueSummary;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.venue.dto.VenueCreateRequest;
import co.za.diwakae.venue.dto.VenueProfileRequest;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class VenueProfileServiceTest {

    private static final long ACCOUNT_ID = 1L;
    private static final long PROFILE_ID = 9L;
    private static final long SECOND_PROFILE_ID = 10L;
    private static final long OTHER_ACCOUNT_ID = 2L;

    @Mock
    private VenueProfileRepository venueProfileRepository;

    @Mock
    private MediaUrlBuilder mediaUrlBuilder;

    private VenueProfileService venueProfileService;

    @BeforeEach
    void setUp() {
        venueProfileService = new VenueProfileService(
                venueProfileRepository,
                new VenueResponseMapper(mediaUrlBuilder));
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

        VenueProfileResponse response = venueProfileService.createProfile(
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

        VenueProfileResponse first = venueProfileService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("First", "Nomsa", "0115550100", "1 Main Road",
                        "Braamfontein", "2001", VenueType.LIVE_MUSIC_VENUE, "One"));
        VenueProfileResponse second = venueProfileService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("Second", null, null, null, null, null, null, null));

        assertThat(first.venueName()).isEqualTo("First");
        assertThat(first.venueType()).isEqualTo("LIVE_MUSIC_VENUE");
        assertThat(second.venueName()).isEqualTo("Second");
        assertThat(second.contactPerson()).isEqualTo("Second");
        verify(venueProfileRepository, org.mockito.Mockito.times(2)).save(any(VenueProfile.class));
    }

    @Test
    void createProfile_rejectsAMissingVenueName() {
        assertThatThrownBy(() -> venueProfileService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest(null, null, null, null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("venueName");

        verify(venueProfileRepository, never()).save(any());
    }

    @Test
    void createProfile_rejectsABlankVenueName() {
        assertThatThrownBy(() -> venueProfileService.createProfile(
                ACCOUNT_ID, new VenueCreateRequest("  ", null, null, null, null, null, null, null)))
                .isInstanceOf(InvalidVenueProfileException.class)
                .hasMessageContaining("venueName");
    }

    @Test
    void createProfile_rejectsAFieldLongerThanItsColumn() {
        assertThatThrownBy(() -> venueProfileService.createProfile(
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

        List<VenueProfileResponse> profiles = venueProfileService.getProfiles(ACCOUNT_ID);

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

        VenueProfileResponse response = venueProfileService.getPublicProfile(PROFILE_ID);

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

        assertThatThrownBy(() -> venueProfileService.getPublicProfile(PROFILE_ID))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------- update

    @Test
    void updateProfile_changesOnlyTheProvidedFields() {
        VenueProfile profile = profile();
        given(venueProfileRepository.findByIdAndUserId(PROFILE_ID, ACCOUNT_ID))
                .willReturn(Optional.of(profile));

        VenueProfileResponse response = venueProfileService.updateProfile(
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

        VenueProfileResponse response = venueProfileService.updateProfile(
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

        assertThatThrownBy(() -> venueProfileService.updateProfile(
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

        assertThatThrownBy(() -> venueProfileService.updateProfile(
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

        assertThatThrownBy(() -> venueProfileService.updateProfile(
                PROFILE_ID,
                OTHER_ACCOUNT_ID,
                new VenueProfileRequest("Renamed", null, null, null, null, null, null, null)))
                .isInstanceOf(VenueProfileNotFoundException.class)
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------------------------------------------------------- summaries

    @Test
    void summariesFor_returnsAnEmptyMapForAnEmptyInput() {
        assertThat(venueProfileService.summariesFor(List.of())).isEmpty();
        verify(venueProfileRepository, never()).findByIdIn(any());
    }

    @Test
    void summariesFor_mapsTheProfileNameAndPositionOneImageAtCardWidth() {
        VenueProfile profile = profile();
        profile.getImages().add(image(profile, 8L, "venues/9/key", (short) 1, 1000, 500));
        given(venueProfileRepository.findByIdIn(Set.of(PROFILE_ID))).willReturn(List.of(profile));
        given(mediaUrlBuilder.url("venues/9/key", 480)).willReturn("/media/venues/9/key-480.jpg");

        Map<Long, VenueSummary> summaries = venueProfileService.summariesFor(List.of(PROFILE_ID));

        assertThat(summaries).containsEntry(
                PROFILE_ID, new VenueSummary("The Venue", "/media/venues/9/key-480.jpg"));
    }

    @Test
    void summariesFor_usesTheNoImageSentinelWhenTheProfileHasNoImage() {
        given(venueProfileRepository.findByIdIn(Set.of(PROFILE_ID))).willReturn(List.of(profile()));

        Map<Long, VenueSummary> summaries = venueProfileService.summariesFor(List.of(PROFILE_ID));

        assertThat(summaries.get(PROFILE_ID).name()).isEqualTo("The Venue");
        assertThat(summaries.get(PROFILE_ID).imageUrl()).isEqualTo(VenueSummary.NO_IMAGE);
        assertThat(summaries.get(PROFILE_ID).imageUrl()).isEmpty();
        assertThat(summaries.get(PROFILE_ID).hasImage()).isFalse();
        verify(mediaUrlBuilder, never()).url(any(), anyInt());
    }

    @Test
    void summariesFor_isKeyedByProfileIdAndOmitsMissingProfiles() {
        given(venueProfileRepository.findByIdIn(Set.of(PROFILE_ID, SECOND_PROFILE_ID)))
                .willReturn(List.of(profile()));

        Map<Long, VenueSummary> summaries =
                venueProfileService.summariesFor(List.of(PROFILE_ID, SECOND_PROFILE_ID));

        assertThat(summaries).containsOnlyKeys(PROFILE_ID);
    }

    // ---------------------------------------------------------- ownership

    @Test
    void isOwnedBy_trueOnlyForTheAccountsOwnVenue() {
        given(venueProfileRepository.existsByIdAndUserId(PROFILE_ID, ACCOUNT_ID)).willReturn(true);
        given(venueProfileRepository.existsByIdAndUserId(PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThat(venueProfileService.isOwnedBy(PROFILE_ID, ACCOUNT_ID)).isTrue();
        assertThat(venueProfileService.isOwnedBy(PROFILE_ID, OTHER_ACCOUNT_ID)).isFalse();
        assertThat(venueProfileService.isOwnedBy(null, ACCOUNT_ID)).isFalse();
        assertThat(venueProfileService.isOwnedBy(PROFILE_ID, null)).isFalse();
    }
}
