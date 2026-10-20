package co.za.diwakae.event.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Builds the public, relative URLs for stored variants:
 * {@code ${app.media.public-base-url}/${objectKey}-${width}.jpg}.
 */
@Component
public class MediaUrlBuilder {

    private final String publicBaseUrl;

    public MediaUrlBuilder(@Value("${app.media.public-base-url:/media}") String publicBaseUrl) {
        String value = publicBaseUrl == null || publicBaseUrl.isBlank() ? "/media" : publicBaseUrl.trim();
        while (value.endsWith("/") && value.length() > 1) {
            value = value.substring(0, value.length() - 1);
        }
        this.publicBaseUrl = value;
    }

    public String url(String objectKey, int width) {
        return publicBaseUrl + "/" + objectKey + "-" + width + ".jpg";
    }
}
