package co.za.diwakae.event.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

/**
 * Serves locally stored event-image variants at {@code /media/**} in dev and local runs.
 * Production nginx serves the same directory directly. Variant file names are immutable UUIDs, so
 * the response can be cached for a year.
 */
@Configuration
public class MediaWebConfig implements WebMvcConfigurer {

    private final String mediaLocation;

    public MediaWebConfig(@Value("${app.media.root:./build/media}") String mediaRoot) {
        Path root = Paths.get(mediaRoot).toAbsolutePath().normalize();
        String location = root.toUri().toString();
        this.mediaLocation = location.endsWith("/") ? location : location + "/";
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/media/**")
                .addResourceLocations(mediaLocation)
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }
}
