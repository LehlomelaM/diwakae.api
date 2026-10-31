package co.za.diwakae.config;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Hands method-security denials back to the Spring Security filter chain.
 *
 * <p>URL-rule denials are produced by Spring Security's {@code AuthorizationFilter} before a
 * request ever reaches Spring MVC, so {@code ExceptionTranslationFilter} applies the
 * authentication entry point (401) or access denied handler (403) configured in
 * {@link SecurityConfig}. {@code @PreAuthorize} denials, however, are thrown while the
 * controller method is invoked and would otherwise be seen first by MVC's
 * {@code ExceptionHandlerExceptionResolver}; the catch-all in {@code GlobalExceptionHandler}
 * would map them to a 500. Rethrowing here lets the denial propagate to
 * {@code ExceptionTranslationFilter}, so method security keeps exactly the same
 * status-only 401/403 policy as the URL rules it backs up.
 *
 * <p>Ordered ahead of {@code GlobalExceptionHandler} so its catch-all never intercepts the
 * denial. The rethrow is deliberate: {@code ExceptionHandlerExceptionResolver} sees that the
 * handler threw the original exception and returns {@code null}, leaving the exception to
 * continue through the resolver chain and out of the DispatcherServlet.
 *
 * <p>This is a documented deviation from the normal error contract: method-security denials,
 * like filter-chain denials, are status-only 401/403 responses with no {@code ErrorResponse}
 * body. The security layer must not hand-roll error JSON.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityAccessDeniedAdvice {

    @ExceptionHandler(AccessDeniedException.class)
    public void rethrow(AccessDeniedException accessDeniedException) throws AccessDeniedException {
        throw accessDeniedException;
    }
}
