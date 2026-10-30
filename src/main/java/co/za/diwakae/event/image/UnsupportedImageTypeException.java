package co.za.diwakae.event.image;

/** The declared content type, or the decoded format, is not JPEG or PNG. */
public class UnsupportedImageTypeException extends RuntimeException {

    public UnsupportedImageTypeException(String message) {
        super(message);
    }
}
