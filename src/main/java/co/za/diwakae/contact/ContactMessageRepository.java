package co.za.diwakae.contact;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Storage for contact submissions. MVP2 has no admin API, so reading happens directly in the
 * database and no query methods are needed yet.
 */
public interface ContactMessageRepository extends JpaRepository<ContactMessage, Long> {
}
