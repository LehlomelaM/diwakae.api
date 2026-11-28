package co.za.diwakae.event.image;

import co.za.diwakae.common.exception.UnsupportedMediaTypeException;

/** The declared content type, or the decoded format, is not JPEG or PNG. */
public class UnsupportedImageTypeException extends UnsupportedMediaTypeException {

    public UnsupportedImageTypeException(String message) {
        super(message);
    }
}
