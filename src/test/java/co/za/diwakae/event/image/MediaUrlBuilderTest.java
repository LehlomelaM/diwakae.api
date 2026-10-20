package co.za.diwakae.event.image;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MediaUrlBuilderTest {

    @Test
    void normalizesTrailingSlashesInTheConfiguredBaseUrl() {
        assertThat(new MediaUrlBuilder("/media///").url("events/42/key", 480))
                .isEqualTo("/media/events/42/key-480.jpg");
    }

    @Test
    void usesTheDefaultBaseWhenTheConfiguredValueIsBlank() {
        assertThat(new MediaUrlBuilder("  ").url("events/42/key", 960))
                .isEqualTo("/media/events/42/key-960.jpg");
    }

    @Test
    void keepsAnAbsoluteBaseUrlWithoutADoubleSlash() {
        assertThat(new MediaUrlBuilder("https://cdn.example.com/media/").url("events/42/key", 1600))
                .isEqualTo("https://cdn.example.com/media/events/42/key-1600.jpg");
    }
}
