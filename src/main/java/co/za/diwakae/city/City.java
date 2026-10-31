package co.za.diwakae.city;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.Objects;

@Entity
@Table(name = "cities")
public class City {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    /** Required by JPA. Application code creates cities through {@link #builder()}. */
    protected City() {
    }

    public static CityBuilder builder() {
        return new CityBuilder();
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

    /** Builds a complete city row; the name invariant is checked here. */
    public static class CityBuilder {

        private Long id;
        private String name;

        CityBuilder() {
        }

        public CityBuilder id(Long id) {
            this.id = id;
            return this;
        }

        public CityBuilder name(String name) {
            this.name = name;
            return this;
        }

        public City build() {
            City city = new City();
            city.id = id;
            city.setName(Objects.requireNonNull(name, "name"));
            return city;
        }
    }
}
