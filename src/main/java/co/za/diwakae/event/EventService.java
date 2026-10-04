package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.ZoneOffset;

@Service
public class EventService {

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);

    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final CityRepository cityRepository;

    public EventService(EventRepository eventRepository, UserRepository userRepository, CityRepository cityRepository) {
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.cityRepository = cityRepository;
    }

    @Transactional
    public EventResponse createEvent(EventRequest request, String venueEmail) {
        User venue = venueByEmail(venueEmail);
        City city = cityById(request.cityId());

        Event event = Event.builder()
                .venue(venue)
                .title(request.title())
                .description(request.description())
                .eventDate(request.eventDate().withOffsetSameInstant(SAST))
                .city(city)
                .build();

        return toResponse(eventRepository.save(event));
    }

    @Transactional(readOnly = true)
    public Page<EventResponse> getEvents(int page, int size, Long cityId) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("eventDate").ascending());
        Page<Event> events = cityId == null
                ? eventRepository.findAll(pageRequest)
                : eventRepository.findByCityId(cityId, pageRequest);
        return events.map(this::toResponse);
    }

    private User venueByEmail(String venueEmail) {
        return userRepository.findByEmail(venueEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated venue not found"));
    }

    private City cityById(Long cityId) {
        return cityRepository.findById(cityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown city id: " + cityId));
    }

    private EventResponse toResponse(Event event) {
        User venue = event.getVenue();
        City city = event.getCity();
        return new EventResponse(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getEventDate().withOffsetSameInstant(SAST),
                city.getId(),
                city.getName(),
                venue.getId(),
                venue.getEmail(),
                venue.getName());
    }
}
