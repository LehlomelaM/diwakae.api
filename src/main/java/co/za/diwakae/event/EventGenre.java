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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventGenre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    /**
     * Lazy: mapping a page of events reads the genre name for each link. The event's genre links are
     * loaded with one {@code SUBSELECT} per page, so the remaining cost is one proxy per genre, not
     * one query per event.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "genre_id", nullable = false)
    private Genre genre;

    @Column(name = "position", nullable = false)
    private int position;
}
