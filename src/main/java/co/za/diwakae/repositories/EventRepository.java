package co.za.diwakae.repositories;

import co.za.diwakae.models.Event;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {
}