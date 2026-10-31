package co.za.diwakae.event;

import co.za.diwakae.city.City;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Entity
@Table(name = "events", indexes = {
        @Index(name = "idx_events_city_id", columnList = "city_id"),
        @Index(name = "idx_events_venue_profile_id", columnList = "venue_profile_id")
})
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The venue page that owns this event, as {@code venue_profiles.id}.
     *
     * <p>Deliberately a plain scalar: the venue feature owns {@code VenueProfile}, and mapping it
     * here would create a package cycle between the event and venue features. Display data and
     * ownership checks go through {@link VenueSummaryProvider} instead.</p>
     */
    @Column(name = "venue_profile_id", nullable = false)
    private Long venueProfileId;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "event_date", nullable = false)
    private OffsetDateTime eventDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "city_id", nullable = false)
    private City city;

    /**
     * Ordered genres for this event. Position 1 is the "main" genre by display convention only.
     *
     * <p>{@link FetchMode#SUBSELECT} mirrors the images collection below: a page of events loads all
     * of its genre links in one extra query instead of one query per event, and the collection is
     * never joined into the paginated feed query (which would force Hibernate to paginate in
     * memory).</p>
     */
    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Fetch(FetchMode.SUBSELECT)
    private List<EventGenre> genres = new ArrayList<>();

    /**
     * Venue-uploaded images, ordered by their 1..3 display position.
     *
     * <p>{@link FetchMode#SUBSELECT} loads all image collections for the events in the current
     * session with one query. That keeps the paginated feed free of both N+1 selects and a
     * collection join that Hibernate would otherwise have to paginate in memory.</p>
     */
    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Fetch(FetchMode.SUBSELECT)
    private List<EventImage> images = new ArrayList<>();

    /** Required by JPA. Application code creates events through {@link #builder()}. */
    protected Event() {
    }

    public static EventBuilder builder() {
        return new EventBuilder();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getVenueProfileId() {
        return venueProfileId;
    }

    public void setVenueProfileId(Long venueProfileId) {
        this.venueProfileId = Objects.requireNonNull(venueProfileId, "venueProfileId");
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = Objects.requireNonNull(title, "title");
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public OffsetDateTime getEventDate() {
        return eventDate;
    }

    public void setEventDate(OffsetDateTime eventDate) {
        this.eventDate = Objects.requireNonNull(eventDate, "eventDate");
    }

    public City getCity() {
        return city;
    }

    public void setCity(City city) {
        this.city = Objects.requireNonNull(city, "city");
    }

    public List<EventGenre> getGenres() {
        return genres;
    }

    public void setGenres(List<EventGenre> genres) {
        this.genres = Objects.requireNonNull(genres, "genres");
    }

    public List<EventImage> getImages() {
        return images;
    }

    public void setImages(List<EventImage> images) {
        this.images = Objects.requireNonNull(images, "images");
    }

    /** Builds a complete event; creation-time invariants are checked here. */
    public static class EventBuilder {

        private Long id;
        private Long venueProfileId;
        private String title;
        private String description;
        private OffsetDateTime eventDate;
        private City city;
        private List<EventGenre> genres = new ArrayList<>();
        private List<EventImage> images = new ArrayList<>();

        EventBuilder() {
        }

        public EventBuilder id(Long id) {
            this.id = id;
            return this;
        }

        public EventBuilder venueProfileId(Long venueProfileId) {
            this.venueProfileId = venueProfileId;
            return this;
        }

        public EventBuilder title(String title) {
            this.title = title;
            return this;
        }

        public EventBuilder description(String description) {
            this.description = description;
            return this;
        }

        public EventBuilder eventDate(OffsetDateTime eventDate) {
            this.eventDate = eventDate;
            return this;
        }

        public EventBuilder city(City city) {
            this.city = city;
            return this;
        }

        public EventBuilder genres(List<EventGenre> genres) {
            this.genres = genres;
            return this;
        }

        public EventBuilder images(List<EventImage> images) {
            this.images = images;
            return this;
        }

        public Event build() {
            Event event = new Event();
            event.id = id;
            event.venueProfileId = Objects.requireNonNull(venueProfileId, "venueProfileId");
            event.title = Objects.requireNonNull(title, "title");
            event.description = description;
            event.eventDate = Objects.requireNonNull(eventDate, "eventDate");
            event.city = Objects.requireNonNull(city, "city");
            event.genres = Objects.requireNonNull(genres, "genres");
            event.images = Objects.requireNonNull(images, "images");
            return event;
        }
    }
}
