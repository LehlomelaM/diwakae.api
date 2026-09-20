package co.za.diwakae.services;

import co.za.diwakae.dto.EventRequest;
import co.za.diwakae.dto.EventResponse;
import co.za.diwakae.models.Event;
import co.za.diwakae.models.User;
import co.za.diwakae.repositories.EventRepository;
import co.za.diwakae.repositories.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.ZoneOffset;

@Service
public class EventService {

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);

    private final EventRepository eventRepository;
    private final UserRepository userRepository;

    public EventService(EventRepository eventRepository, UserRepository userRepository) {
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public EventResponse createEvent(EventRequest request) {
        User venue = currentVenue();

        Event event = new Event();
        event.setVenue(venue);
        event.setTitle(request.title());
        event.setDescription(request.description());
        event.setEventDate(request.eventDate().withOffsetSameInstant(SAST));
        event.setLocation(request.location());

        return toResponse(eventRepository.save(event));
    }

    @Transactional(readOnly = true)
    public Page<EventResponse> getEvents(int page, int size) {
        return eventRepository.findAll(PageRequest.of(page, size, Sort.by("eventDate").ascending()))
                .map(this::toResponse);
    }

    private User currentVenue() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated venue not found"));
    }

    private EventResponse toResponse(Event event) {
        User venue = event.getVenue();
        return new EventResponse(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getEventDate().withOffsetSameInstant(SAST),
                event.getLocation(),
                venue.getId(),
                venue.getEmail());
    }
}