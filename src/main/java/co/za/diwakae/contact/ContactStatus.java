package co.za.diwakae.contact;

/**
 * Moderation state of a stored contact message. MVP2 has no admin UI; the values exist so the row
 * can be triaged directly in the database later.
 */
public enum ContactStatus {

    NEW,
    READ,
    CLOSED
}
