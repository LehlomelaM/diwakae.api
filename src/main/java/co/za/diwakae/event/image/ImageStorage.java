package co.za.diwakae.event.image;

import java.util.List;

/**
 * Stores and removes the on-disk JPEG variants for an event image. Implementations receive only
 * server-generated keys; user-supplied file names never reach the filesystem.
 */
public interface ImageStorage {

    /**
     * Writes every variant for a new image under {@code events/{eventId}/} and returns the
     * extension-less base object key to persist in the database.
     */
    String store(Long eventId, List<ProcessedVariant> variants);

    /**
     * Removes every variant file belonging to the base key. Idempotent.
     */
    void deleteAll(String objectKey);
}
