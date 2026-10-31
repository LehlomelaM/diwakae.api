package co.za.diwakae.event;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventPageRequestTest {

    @Test
    void mapsToAPageableSortedByEventDateAscending() {
        Pageable pageable = new EventPageRequest(2, 25).toPageable();

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(25);
        assertThat(pageable.getSort().getOrderFor("eventDate").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void rejectsANegativePage() {
        assertThatThrownBy(() -> new EventPageRequest(-1, 10))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("page must be 0 or greater");
    }

    @Test
    void rejectsASizeOutsideOneToOneHundred() {
        assertThatThrownBy(() -> new EventPageRequest(0, 0))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("size must be between 1 and 100");
        assertThatThrownBy(() -> new EventPageRequest(0, 101))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("size must be between 1 and 100");
    }
}
