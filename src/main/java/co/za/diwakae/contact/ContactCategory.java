package co.za.diwakae.contact;

import java.util.Locale;

/**
 * The closed set of reasons a visitor can contact the site. The names are the exact API values and
 * the values stored in {@code contact_messages.category}.
 */
public enum ContactCategory {

    COMPLAINT,
    IMPROVEMENT,
    QUERY,
    SITE_PROBLEM,
    CONTENT_REPORT,
    ACCOUNT_HELP,
    VENUE_PARTNERSHIP;

    /**
     * Parses an API value case-insensitively and trims surrounding whitespace. An unknown value is a
     * client error, never a server error.
     *
     * @throws IllegalArgumentException when the value is not one of the enum names
     */
    public static ContactCategory parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("category is required");
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "category: must be one of " + allowedValues(), ex);
        }
    }

    private static String allowedValues() {
        StringBuilder values = new StringBuilder();
        for (ContactCategory category : values()) {
            if (!values.isEmpty()) {
                values.append(", ");
            }
            values.append(category.name());
        }
        return values.toString();
    }
}
