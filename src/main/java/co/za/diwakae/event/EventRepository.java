package co.za.diwakae.event;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.OffsetDateTime;

public interface EventRepository extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event> {

    @Override
    @EntityGraph(attributePaths = {"venue", "city"})
    Page<Event> findAll(Specification<Event> spec, Pageable pageable);

    @Query("select min(e.eventDate) from Event e")
    OffsetDateTime findMinEventDate();

    @Query("select max(e.eventDate) from Event e")
    OffsetDateTime findMaxEventDate();
}
