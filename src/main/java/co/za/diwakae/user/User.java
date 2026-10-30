package co.za.diwakae.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "users")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "name")
    private String name;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * When the account proved ownership of its email address; {@code null} until then.
     * Hibernate maps {@link Instant} to {@code TIMESTAMP_UTC}, which the PostgreSQL
     * dialect renders as {@code timestamp with time zone}, matching {@code verified_at}
     * in V6 and keeping {@code ddl-auto=validate} happy.
     */
    @Column(name = "verified_at")
    private Instant verifiedAt;

    public boolean isVerified() {
        return verifiedAt != null;
    }

    public void markVerified(Instant timestamp) {
        this.verifiedAt = Objects.requireNonNull(timestamp, "timestamp must not be null");
    }
}
