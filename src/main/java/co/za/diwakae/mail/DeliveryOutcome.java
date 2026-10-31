package co.za.diwakae.mail;

/**
 * What became of one {@link MailService} call.
 *
 * <p>Mail is sent asynchronously, so this reports the <em>hand-off</em>, not the final delivery:
 * once the message has been accepted by the executor the caller has nothing left to decide and
 * the transport logs any later relay failure itself. The values are a closed set and every caller
 * can {@code switch} over them exhaustively.</p>
 */
public enum DeliveryOutcome {

    /** The message was prepared and accepted by the mail executor; delivery happens later. */
    HANDED_OFF,

    /** No relay is configured, so the message was deliberately not sent. A normal state in dev. */
    SKIPPED,

    /** The message could not be prepared or handed to the executor. The cause was logged. */
    FAILED
}
