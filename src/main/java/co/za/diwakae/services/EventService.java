package co.za.diwakae.services;

import co.za.diwakae.dto.EventRequest;
import co.za.diwakae.models.Event;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

@Service
public class EventService {

    // TODO(subagent): inject EventRepository (and UserRepository if needed).
    // Steps:
    //   1. createEvent: resolve the current VENUE user, map EventRequest -> Event,
    //      set venue, persist.
    //   2. getEvents: return a Page<Event> using PageRequest.of(page, size)
    //      sorted by eventDate ascending (upcoming events).
    public Event createEvent(EventRequest request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public Page<Event> getEvents(int page, int size) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}