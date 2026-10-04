package co.za.diwakae.event;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {

    @Override
    @EntityGraph(attributePaths = {"venue", "city"})
    Page<Event> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"venue", "city"})
    Page<Event> findByCityId(Long cityId, Pageable pageable);
}
