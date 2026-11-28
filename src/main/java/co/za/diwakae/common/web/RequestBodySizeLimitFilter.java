package co.za.diwakae.common.web;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.dto.ErrorResponse;
import co.za.diwakae.common.exception.ErrorResponseFactory;
import co.za.diwakae.common.exception.PayloadTooLargeException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Objects;

/**
 * Enforces one byte ceiling for request bodies across the whole application. A body whose declared
 * {@code Content-Length} already exceeds the limit is refused before a single byte is read, and
 * everything else is counted as it streams, aborting on the first byte past the limit. An oversized
 * body is never buffered whole first. A request that declares no {@code Content-Length} (chunked
 * transfer encoding) is therefore covered too, unlike a header-only check.
 *
 * <p><strong>Multipart uploads are exempt.</strong> Photo uploads legitimately reach 10 MB and are
 * already bounded by {@code spring.servlet.multipart.max-file-size} /
 * {@code max-request-size}; applying this ceiling would reject every image. The exemption is by
 * content type rather than by path because a path list drifts: a new upload endpoint on a path
 * nobody remembered to add would silently be capped at 64 KB, while a content type describes the
 * body itself. The cost is that any <em>future</em> endpoint accepting a large non-multipart body
 * (for example a JSON import) must be exempted here deliberately.</p>
 *
 * <p><strong>How the 413 body is produced.</strong> A declared {@code Content-Length} over the
 * limit is answered directly by this filter; a streamed body throws {@code BodyLimitExceeded}
 * while Spring MVC is reading it. The message converter can only report an aborted read as
 * unreadable input, so it surfaces as {@code HttpMessageNotReadableException} with the limit
 * exception in its cause chain; {@link co.za.diwakae.common.exception.GlobalExceptionHandler}
 * recognises that cause and answers {@code 413} with the standard {@link ErrorResponse} instead of
 * the generic 400. If the limit exception ever escapes MVC instead (a body read outside the
 * dispatcher by another filter), this filter catches it and writes the same body through
 * {@link ErrorResponseFactory}. Both routes use the published shape; it does not delegate to the
 * container error page, which would return an HTML/whitespace page rather than the published
 * JSON. A response another layer has already committed or completed is left alone.</p>
 *
 * <p><strong>Ordering.</strong> Registered ahead of Spring Security (whose filter chain is ordered
 * at {@code -100}), so an oversized body is refused before authentication runs and before any
 * token parsing, and the ceiling applies to unauthenticated endpoints such as
 * {@code POST /api/contact} and {@code POST /api/auth/**} too. The offset from
 * {@link Ordered#HIGHEST_PRECEDENCE} leaves room for a genuinely first filter and keeps this one
 * from sitting at the very front for no reason.</p>
 */
@Component
public class RequestBodySizeLimitFilter extends OncePerRequestFilter implements Ordered {

    private static final String MULTIPART_PREFIX = "multipart/";
    private static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    private final ErrorResponseFactory errorResponses;
    private final ObjectMapper objectMapper;
    private final long maxRequestBytes;

    public RequestBodySizeLimitFilter(
            ErrorResponseFactory errorResponses,
            ObjectMapper objectMapper,
            @Value("${app.http.max-request-bytes:65536}") long maxRequestBytes) {
        if (maxRequestBytes < 1) {
            throw new IllegalArgumentException("app.http.max-request-bytes must be >= 1");
        }
        this.errorResponses = Objects.requireNonNull(errorResponses, "errorResponses");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.maxRequestBytes = maxRequestBytes;
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (isMultipart(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (request.getContentLengthLong() > maxRequestBytes) {
            writeTooLarge(response);
            return;
        }

        try {
            filterChain.doFilter(new BoundedRequest(request, maxRequestBytes), response);
        } catch (BodyLimitExceeded ex) {
            writeTooLarge(response);
        }
    }

    /**
     * Multipart is matched on the header alone and never on the path; see the class javadoc.
     */
    private static boolean isMultipart(HttpServletRequest request) {
        String contentType = request.getContentType();
        return contentType != null
                && contentType.regionMatches(true, 0, MULTIPART_PREFIX, 0, MULTIPART_PREFIX.length());
    }

    /**
     * Only writes when nothing else has answered yet. MVC's own mapping commits the status first,
     * so this is a fallback for a body read that never reached the dispatcher.
     */
    private void writeTooLarge(HttpServletResponse response) throws IOException {
        if (response.isCommitted() || response.getStatus() != HttpStatus.OK.value()) {
            return;
        }
        ResponseEntity<ErrorResponse> built =
                errorResponses.create(HttpStatus.CONTENT_TOO_LARGE, ErrorMessages.PAYLOAD_TOO_LARGE);
        response.setStatus(built.getStatusCode().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), built.getBody());
    }

    /**
     * Signals the ceiling was crossed. A subtype of the domain exception so the framework maps it
     * to the published 413 body, and distinguishable so this filter only handles its own signal.
     */
    private static final class BodyLimitExceeded extends PayloadTooLargeException {

        private BodyLimitExceeded() {
            super(ErrorMessages.PAYLOAD_TOO_LARGE);
        }
    }

    private static final class BoundedRequest extends HttpServletRequestWrapper {

        private final long maxRequestBytes;

        private BoundedRequest(HttpServletRequest request, long maxRequestBytes) {
            super(request);
            this.maxRequestBytes = maxRequestBytes;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            return new BoundedServletInputStream(super.getInputStream(), maxRequestBytes);
        }
    }

    /**
     * Counts the bytes a caller pulls and fails as soon as the running total passes the limit.
     * {@code getReader()} is deliberately not wrapped: byte-oriented converters, which is how every
     * JSON body in this API is read, go through {@code getInputStream()}.
     */
    private static final class BoundedServletInputStream extends ServletInputStream {

        private final ServletInputStream delegate;
        private final long maxRequestBytes;
        private long consumed;

        private BoundedServletInputStream(ServletInputStream delegate, long maxRequestBytes) {
            this.delegate = delegate;
            this.maxRequestBytes = maxRequestBytes;
        }

        @Override
        public int read() throws IOException {
            int next = delegate.read();
            if (next != -1) {
                count(1);
            }
            return next;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = delegate.read(buffer, offset, length);
            if (read > 0) {
                count(read);
            }
            return read;
        }

        @Override
        public boolean isFinished() {
            return delegate.isFinished();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            delegate.setReadListener(listener);
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        private void count(int bytes) {
            consumed += bytes;
            if (consumed > maxRequestBytes) {
                throw new BodyLimitExceeded();
            }
        }
    }
}
