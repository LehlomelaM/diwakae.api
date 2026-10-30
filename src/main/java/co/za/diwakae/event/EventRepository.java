package co.za.diwakae.event;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event> {

    @Override
    @EntityGraph(attributePaths = {"venue", "city"})
    Page<Event> findAll(Specification<Event> spec, Pageable pageable);

    /**
     * The single event view (detail and edit form). The owner and city are fetched with the row; the
     * images and genres stay lazy and are loaded by the {@code SUBSELECT} fetches on the entity, so
     * no collection is joined into a paginated query.
     */
    @EntityGraph(attributePaths = {"venue", "city"})
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findWithVenueAndCityById(@Param("id") Long id);

    /**
     * A venue's own events, past and future. Only to-one associations are fetched into the page;
     * collections use the entity's {@code SUBSELECT} fetches.
     */
    @EntityGraph(attributePaths = {"venue", "city"})
    Page<Event> findByVenueId(Long venueId, Pageable pageable);

    /**
     * Loads an event with its owner and images in one query for the image upload/delete paths.
     * The feed relies on the {@code SUBSELECT} fetch on {@link Event#getImages()} instead, because
     * joining a collection into a paginated query makes Hibernate paginate in memory.
     */
    @EntityGraph(attributePaths = {"venue", "images"})
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findWithImagesById(@Param("id") Long id);

    /**
     * Locks the event row while the upload path re-checks the image count, chooses the first free
     * position and inserts the new image. The lock serializes concurrent uploads for one event;
     * the unique {@code (event_id, position)} constraint remains the database-level final guard.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"venue", "images"})
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findWithImagesByIdForUpdate(@Param("id") Long id);

    @Query("select min(e.eventDate) from Event e")
    OffsetDateTime findMinEventDate();

    @Query("select max(e.eventDate) from Event e")
    OffsetDateTime findMaxEventDate();
}
