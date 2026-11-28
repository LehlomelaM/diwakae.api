package co.za.diwakae.venue;

import co.za.diwakae.event.VenueSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class VenueServiceTest {

    @Mock
    private VenueProfileService venueProfileService;

    private VenueService venueService;

    @BeforeEach
    void setUp() {
        venueService = new VenueService(venueProfileService);
    }

    @Test
    void summariesFor_delegatesToTheProfileService() {
        Map<Long, VenueSummary> expected =
                Map.of(9L, new VenueSummary("The Venue", VenueSummary.NO_IMAGE));
        given(venueProfileService.summariesFor(List.of(9L))).willReturn(expected);

        assertThat(venueService.summariesFor(List.of(9L))).isSameAs(expected);
    }

    @Test
    void isOwnedBy_delegatesToTheProfileService() {
        given(venueProfileService.isOwnedBy(9L, 1L)).willReturn(true);
        given(venueProfileService.isOwnedBy(9L, 2L)).willReturn(false);

        assertThat(venueService.isOwnedBy(9L, 1L)).isTrue();
        assertThat(venueService.isOwnedBy(9L, 2L)).isFalse();
    }
}
