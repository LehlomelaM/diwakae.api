package co.za.diwakae.event;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VenueSummaryTest {

    @Test
    void nullImageUrl_isNormalizedToTheNoImageSentinel() {
        VenueSummary summary = new VenueSummary("The Venue", null);

        assertThat(summary.imageUrl()).isEqualTo(VenueSummary.NO_IMAGE);
        assertThat(summary.hasImage()).isFalse();
    }

    @Test
    void anImageUrlIsKeptAndReportedAsPresent() {
        VenueSummary summary = new VenueSummary("The Venue", "/media/venues/9/key-480.jpg");

        assertThat(summary.imageUrl()).isEqualTo("/media/venues/9/key-480.jpg");
        assertThat(summary.hasImage()).isTrue();
    }

    @Test
    void aNullNameIsRejectedAtConstruction() {
        assertThatThrownBy(() -> new VenueSummary(null, VenueSummary.NO_IMAGE))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name");
    }
}
