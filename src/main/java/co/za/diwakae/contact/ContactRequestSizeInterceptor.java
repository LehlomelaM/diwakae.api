package co.za.diwakae.contact;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Rejects an obviously oversized contact request before Spring reads and deserializes the whole
 * body. Bean Validation still caps every field, so a chunked request without a {@code
 * Content-Length} header cannot grow without bound in the database either.
 */
@Component
public class ContactRequestSizeInterceptor implements HandlerInterceptor {

    private final long maxRequestBytes;

    public ContactRequestSizeInterceptor(
            @Value("${app.contact.max-request-bytes:16384}") long maxRequestBytes) {
        if (maxRequestBytes < 1) {
            throw new IllegalArgumentException("app.contact.max-request-bytes must be >= 1");
        }
        this.maxRequestBytes = maxRequestBytes;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        long declaredLength = request.getContentLengthLong();
        if (declaredLength > maxRequestBytes) {
            throw new ResponseStatusException(
                    HttpStatus.CONTENT_TOO_LARGE,
                    "Request body exceeds the maximum allowed size");
        }
        return true;
    }
}
