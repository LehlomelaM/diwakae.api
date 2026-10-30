package co.za.diwakae.event.image;

import co.za.diwakae.common.exception.StorageException;

/**
 * The media subsystem could not complete a server-side step: writing the variants to disk, deleting
 * them, or re-encoding the JPEG output. The cause is logged; the message never reaches the client
 * because a 500 always answers with the generic error text.
 */
public class MediaStorageException extends StorageException {

    public MediaStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
