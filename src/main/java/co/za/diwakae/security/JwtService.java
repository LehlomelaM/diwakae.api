package co.za.diwakae.security;

import co.za.diwakae.models.User;
import org.springframework.stereotype.Component;

@Component
public class JwtService {

    // TODO(subagent): generate a signed JWT for the given user (claim: role),
    // and provide a validation method + subject/email extraction methods.
    // Use io.jsonwebtoken (jjwt) with a secret from configuration.
    public String generateToken(User user) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}