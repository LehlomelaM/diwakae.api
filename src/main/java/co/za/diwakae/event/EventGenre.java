package co.za.diwakae.event;

import co.za.diwakae.genre.Genre;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.Objects;

/**
 * Join entity linking an {@link Event} to a {@link Genre} with an explicit display {@code position}.
 *
 * <p>The position is purely display ordering: {@code position == 1} is the "main" genre by
 * convention. There is no separate main flag and no business rule attached to position beyond the
 * order in which the client supplied the genres.</p>
 */
@Entity
@Table(
        name = "event_genres",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_event_genres_event_position", columnNames = {"event_id", "position"}),
                @UniqueConstraint(name = "uk_event_genres_event_genre", columnNames = {"event_id", "genre_id"})
        },
        indexes = @Index(name = "idx_event_genres_genre_id", columnList = "genre_id"))
public class EventGenre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    /**
     * Lazy: mapping a page of events reads the genre name for each link. The event's genre links are
     * loaded with one {@code SUBSELECT} per page, so the remaining proxy initialisation is batched
     * by {@code Genre}'s batch size instead of one query per link.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "genre_id", nullable = false)
    private Genre genre;

    @Column(name = "position", nullable = false)
    private int position;

    /** Required by JPA. Application code creates links through {@link #builder()}. */
    protected EventGenre() {
    }

    public static EventGenreBuilder builder() {
        return new EventGenreBuilder();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Event getEvent() {
        return event;
    }

    public void setEvent(Event event) {
        this.event = Objects.requireNonNull(event, "event");
    }

    public Genre getGenre() {
        return genre;
    }

    public void setGenre(Genre genre) {
        this.genre = Objects.requireNonNull(genre, "genre");
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        if (position < 1) {
            throw new IllegalArgumentException("position must be 1 or greater");
        }
        this.position = position;
    }

    /** Builds a complete genre link; creation-time invariants are checked here. */
    public static class EventGenreBuilder {

        private Long id;
        private Event event;
        private Genre genre;
        private int position;

        EventGenreBuilder() {
        }

        public EventGenreBuilder id(Long id) {
            this.id = id;
            return this;
        }

        public EventGenreBuilder event(Event event) {
            this.event = event;
            return this;
        }

        public EventGenreBuilder genre(Genre genre) {
            this.genre = genre;
            return this;
        }

        public EventGenreBuilder position(int position) {
            this.position = position;
            return this;
        }

        public EventGenre build() {
            EventGenre eventGenre = new EventGenre();
            eventGenre.id = id;
            eventGenre.event = Objects.requireNonNull(event, "event");
            eventGenre.genre = Objects.requireNonNull(genre, "genre");
            eventGenre.setPosition(position);
            return eventGenre;
        }
    }
}
