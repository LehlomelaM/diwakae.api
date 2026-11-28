package co.za.diwakae.venue;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface VenueProfileRepository extends JpaRepository<VenueProfile, Long> {

    /** Every venue page owned by one account, with images, in creation order. */
    @EntityGraph(attributePaths = "images")
    List<VenueProfile> findByUserIdOrderByIdAsc(Long userId);

    /** One venue page resolved from its id and owner; a foreign page is absent, never 403. */
    @EntityGraph(attributePaths = "images")
    Optional<VenueProfile> findByIdAndUserId(Long id, Long userId);

    /** Public read by id; images are fetched with the profile. */
    @EntityGraph(attributePaths = "images")
    @Query("select p from VenueProfile p where p.id = :id")
    Optional<VenueProfile> findWithImagesById(@Param("id") Long id);

    /**
     * Locks one venue page while an upload re-checks the image count and inserts the next position.
     * The lock serializes concurrent uploads for that venue; the unique
     * {@code (venue_id, position)} constraint remains the database-level final guard. The caller
     * must still check ownership after locking, because the id alone does not prove it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "images")
    @Query("select p from VenueProfile p where p.id = :id")
    Optional<VenueProfile> findByIdForUpdate(@Param("id") Long id);

    /** Batch lookup for the event feed, keyed by {@code venue_profiles.id}. */
    @EntityGraph(attributePaths = "images")
    List<VenueProfile> findByIdIn(Collection<Long> ids);

    boolean existsByIdAndUserId(Long id, Long userId);
}
