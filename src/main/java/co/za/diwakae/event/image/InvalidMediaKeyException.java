package co.za.diwakae.event.image;

/**
 * A media object key is outside the whitelist of key shapes this service generates
 * ({@code events/{id}/{uuid}}, {@code venues/{id}/{uuid}}). Keys are always server-generated, so a
 * key that does not match is either a crafted value or a bug, never a client-supplied file name.
 */
public class InvalidMediaKeyException extends RuntimeException {

    public InvalidMediaKeyException() {
        super("Invalid media object key");
    }
}
