package co.za.diwakae.contact;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContactCategoryTest {

    @Test
    void parse_acceptsEveryDocumentedValue() {
        for (ContactCategory category : ContactCategory.values()) {
            assertThat(ContactCategory.parse(category.name())).isEqualTo(category);
        }
    }

    @Test
    void parse_isCaseInsensitiveAndTrimsWhitespace() {
        assertThat(ContactCategory.parse("  site_problem "))
                .isEqualTo(ContactCategory.SITE_PROBLEM);
    }

    @Test
    void parse_rejectsAnUnknownValueWithTheAllowedList() {
        assertThatThrownBy(() -> ContactCategory.parse("HACK"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("category")
                .hasMessageContaining("VENUE_PARTNERSHIP");
    }

    @Test
    void parse_rejectsNull() {
        assertThatThrownBy(() -> ContactCategory.parse(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("category");
    }
}
