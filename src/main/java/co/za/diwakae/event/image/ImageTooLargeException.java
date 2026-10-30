package co.za.diwakae.event.image;

/** The uploaded file exceeds the configured per-file byte limit. */
public class ImageTooLargeException extends RuntimeException {

    public ImageTooLargeException(String message) {
        super(message);
    }
}
