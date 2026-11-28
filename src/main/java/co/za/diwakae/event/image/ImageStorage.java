package co.za.diwakae.event.image;

import java.util.List;

/**
 * Stores and removes the on-disk JPEG variants for an image owned by an event or a venue profile.
 * Implementations receive only server-generated keys; user-supplied file names never reach the
 * filesystem.
 */
public interface ImageStorage {

    /**
     * Writes every variant for a new event image under {@code events/{eventId}/} and returns the
     * extension-less base object key to persist in the database.
     */
    default String store(Long eventId, List<ProcessedVariant> variants) {
        return store(ImageNamespace.EVENTS, eventId, variants);
    }

    /**
     * Writes every variant for a new image under {@code <namespace>/{ownerId}/} and returns the
     * extension-less base object key to persist in the database.
     */
    String store(ImageNamespace namespace, Long ownerId, List<ProcessedVariant> variants);

    /**
     * Removes every variant file belonging to the base key. Idempotent.
     *
     * @throws InvalidMediaKeyException when the key is outside the whitelisted key shapes
     * @throws MediaStorageException    when the files exist but cannot be removed
     */
    void deleteAll(String objectKey);
}
