package co.za.diwakae.auth;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.exception.EmailNotVerifiedException;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserAccountService;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Turns the account seam's credential check into the login outcome.
 *
 * <p>{@link UserAccountService#authenticate} owns the hash comparison and the rule that an unknown
 * email and a wrong password are indistinguishable: both return {@link java.util.Optional#empty()}.
 * This class maps that empty result to {@link BadCredentialsException} (401) and a matching
 * password on an unverified account to {@link EmailNotVerifiedException} (403). The two meanings
 * never share one exception.</p>
 */
@Service
public class CredentialsVerifier {

    private final UserAccountService accountService;

    public CredentialsVerifier(UserAccountService accountService) {
        this.accountService = Objects.requireNonNull(accountService, "accountService");
    }

    /**
     * Returns the verified account for a correct password.
     *
     * @throws BadCredentialsException   when the email is unknown or the password is wrong
     * @throws EmailNotVerifiedException when the password is correct but the address is unverified
     */
    public User verify(String email, String password) {
        User user = accountService.authenticate(email, password)
                .orElseThrow(CredentialsVerifier::failedLogin);

        if (!user.isVerified()) {
            throw new EmailNotVerifiedException();
        }
        return user;
    }

    private static BadCredentialsException failedLogin() {
        return new BadCredentialsException(ErrorMessages.INVALID_CREDENTIALS);
    }
}
