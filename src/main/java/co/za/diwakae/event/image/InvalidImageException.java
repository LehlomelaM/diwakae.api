package co.za.diwakae.event.image;

import co.za.diwakae.common.exception.InvalidRequestException;

/**
 * The uploaded bytes are not a usable image: empty, undecodable, or larger than the pixel budget.
 * The client can fix this by uploading a different file.
 */
public class InvalidImageException extends InvalidRequestException {

    public InvalidImageException(String message) {
        super(message);
    }

    public InvalidImageException(String message, Throwable cause) {
        super(message, cause);
    }
}
