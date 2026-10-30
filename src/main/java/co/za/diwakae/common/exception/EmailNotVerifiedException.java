package co.za.diwakae.common.exception;

import co.za.diwakae.common.ErrorMessages;

/**
 * The caller proved the password but the account has not verified its email address yet.
 *
 * <p>Mapped to {@code 403} by {@link GlobalExceptionHandler}. It is a distinct type rather than a
 * {@code ResponseStatusException} with a flag so a feature cannot change the status or the message
 * at the call site, and so the 401 ("wrong credentials") and 403 ("correct credentials, account
 * not usable yet") meanings never share one exception.
 *
 * <p>The message is fixed and reveals nothing beyond the 403 itself: it names no address, no token
 * and no stored value.
 */
public class EmailNotVerifiedException extends ForbiddenActionException {

    public EmailNotVerifiedException() {
        super(ErrorMessages.EMAIL_NOT_VERIFIED);
    }
}
