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

    /** One profile per account, with its images, for reads and partial updates. */
    @EntityGraph(attributePaths = "images")
    Optional<VenueProfile> findByUserId(Long userId);

    /**
     * Locks the profile row while an upload re-checks the image count and inserts the next position.
     * The lock serializes concurrent uploads for one venue; the unique
     * {@code (venue_id, position)} constraint remains the database-level final guard.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from VenueProfile p where p.userId = :userId")
    Optional<VenueProfile> findByUserIdForUpdate(@Param("userId") Long userId);

    /** Batch lookup for the event feed; images are fetched, not loaded per profile. */
    @EntityGraph(attributePaths = "images")
    List<VenueProfile> findByUserIdIn(Collection<Long> userIds);
}
