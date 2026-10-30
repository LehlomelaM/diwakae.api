package co.za.diwakae.event.image;

import co.za.diwakae.common.exception.PayloadTooLargeException;

/** The uploaded file exceeds the configured per-file byte limit. */
public class ImageTooLargeException extends PayloadTooLargeException {

    public ImageTooLargeException(String message) {
        super(message);
    }
}
