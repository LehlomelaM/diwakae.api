package co.za.diwakae.genre;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.util.Objects;

/**
 * A closed vocabulary of event genres.
 *
 * <p>{@link BatchSize} batches proxy initialisation when a page of events maps its genre links,
 * so reading genre names does not turn into one select per link.</p>
 */
@Entity
@Table(name = "genres")
@BatchSize(size = 50)
public class Genre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    /** Required by JPA. Application code creates genres through {@link #builder()}. */
    protected Genre() {
    }

    public static GenreBuilder builder() {
        return new GenreBuilder();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        this.name = name;
    }

    /** Builds a complete genre row; the name invariant is checked here. */
    public static class GenreBuilder {

        private Long id;
        private String name;

        GenreBuilder() {
        }

        public GenreBuilder id(Long id) {
            this.id = id;
            return this;
        }

        public GenreBuilder name(String name) {
            this.name = name;
            return this;
        }

        public Genre build() {
            Genre genre = new Genre();
            genre.id = id;
            genre.setName(Objects.requireNonNull(name, "name"));
            return genre;
        }
    }
}
