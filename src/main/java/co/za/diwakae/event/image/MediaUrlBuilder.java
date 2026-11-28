package co.za.diwakae.event.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Builds the public, relative URLs for stored variants:
 * {@code ${app.media.public-base-url}/${objectKey}-${width}.jpg}.
 */
@Component
public class MediaUrlBuilder {

    private static final String DEFAULT_BASE_URL = "/media";

    private final String publicBaseUrl;

    public MediaUrlBuilder(@Value("${app.media.public-base-url:/media}") String publicBaseUrl) {
        String value = publicBaseUrl == null || publicBaseUrl.isBlank()
                ? DEFAULT_BASE_URL
                : publicBaseUrl.trim();
        while (value.endsWith("/") && value.length() > 1) {
            value = value.substring(0, value.length() - 1);
        }
        this.publicBaseUrl = value;
    }

    public String url(String objectKey, int width) {
        if (width <= 0) {
            throw new IllegalArgumentException("width must be positive");
        }
        return publicBaseUrl + "/" + Objects.requireNonNull(objectKey, "objectKey")
                + "-" + width + ".jpg";
    }
}
