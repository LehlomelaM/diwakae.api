package co.za.diwakae.event.image;

/**
 * The uploaded bytes are not a usable image: empty, undecodable, or larger than the pixel budget.
 * The client can fix this by uploading a different file.
 */
public class InvalidImageException extends RuntimeException {

    public InvalidImageException(String message) {
        super(message);
    }
}
