package co.za.diwakae.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Populates the {@code SecurityContext} from an {@code Authorization: Bearer <token>} header.
 *
 * <p>Token parsing and verification belong to {@link JwtService}; this filter never re-implements
 * them. An absent, malformed, or invalid token leaves the context empty and the chain continues so
 * the authorization rules decide whether the request is anonymous or rejected.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_SCHEME = "Bearer";
    private static final char SCHEME_SEPARATOR = ' ';

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = Objects.requireNonNull(jwtService, "jwtService must not be null");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            bearerToken(request)
                    .flatMap(jwtService::parse)
                    .ifPresent(this::authenticate);
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Extracts the credential from the header. RFC 6750 §2.1 defines the scheme name as
     * case-insensitive, so {@code bearer}, {@code BEARER}, and mixed case are all accepted.
     */
    private static Optional<String> bearerToken(HttpServletRequest request) {
        String header = request.getHeader(AUTHORIZATION_HEADER);
        if (header == null || header.length() <= BEARER_SCHEME.length()) {
            return Optional.empty();
        }
        if (!header.regionMatches(true, 0, BEARER_SCHEME, 0, BEARER_SCHEME.length())) {
            return Optional.empty();
        }
        if (header.charAt(BEARER_SCHEME.length()) != SCHEME_SEPARATOR) {
            return Optional.empty();
        }
        return Optional.of(header.substring(BEARER_SCHEME.length() + 1));
    }

    private void authenticate(AuthenticatedUser user) {
        List<SimpleGrantedAuthority> authorities =
                List.of(new SimpleGrantedAuthority(user.role().getAuthority()));
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(user, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
