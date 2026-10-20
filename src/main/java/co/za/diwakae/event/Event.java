package co.za.diwakae.event;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import co.za.diwakae.city.City;
import co.za.diwakae.user.User;

@Entity
@Table(name = "events", indexes = @Index(name = "idx_events_city_id", columnList = "city_id"))
@Getter
@Setter
@Builder 
@NoArgsConstructor
@AllArgsConstructor 
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id", nullable = false)
    private User venue;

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
     */
    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Builder.Default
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
    @Builder.Default
    private List<EventImage> images = new ArrayList<>();
}