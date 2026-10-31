package co.za.diwakae.event;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * A validated page/size pair for the public event feeds.
 *
 * <p>Validation happens in the canonical constructor, before any repository call, so an invalid
 * page can never reach a {@link Pageable}. Feeds are always sorted by event date ascending.</p>
 */
public record EventPageRequest(int page, int size) {

    private static final int MIN_SIZE = 1;
    private static final int MAX_SIZE = 100;
    private static final String SORT_PROPERTY = "eventDate";

    public EventPageRequest {
        if (page < 0) {
            throw new InvalidPaginationException("page must be 0 or greater");
        }
        if (size < MIN_SIZE || size > MAX_SIZE) {
            throw new InvalidPaginationException(
                    "size must be between " + MIN_SIZE + " and " + MAX_SIZE);
        }
    }

    public Pageable toPageable() {
        return PageRequest.of(page, size, Sort.by(SORT_PROPERTY).ascending());
    }
}
