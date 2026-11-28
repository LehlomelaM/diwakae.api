package co.za.diwakae.common.web;

import co.za.diwakae.common.ErrorMessages;
import co.za.diwakae.common.dto.ErrorResponse;
import co.za.diwakae.common.exception.ErrorResponseFactory;
import co.za.diwakae.common.exception.GlobalExceptionHandler;
import co.za.diwakae.common.exception.ValidationErrorFormatter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RequestBodySizeLimitFilterTest {

    private static final Instant NOW = Instant.parse("2026-11-01T09:00:00Z");
    private static final long LIMIT = 65_536L;
    private static final String PATH = "/api/probe";

    private final ErrorResponseFactory errorResponseFactory =
            new ErrorResponseFactory(Clock.fixed(NOW, ZoneOffset.UTC));
    private final ObjectMapper objectMapper = new ObjectMapper();

    private RequestBodySizeLimitFilter filter;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        filter = new RequestBodySizeLimitFilter(errorResponseFactory, objectMapper, LIMIT);
        mockMvc = MockMvcBuilders.standaloneSetup(new EchoController())
                .setControllerAdvice(new GlobalExceptionHandler(errorResponseFactory, new ValidationErrorFormatter()))
                .addFilter(filter)
                .build();
    }

    @Test
    void doFilter_acceptsABodyExactlyAtTheLimit() throws Exception {
        String body = "a".repeat((int) LIMIT);

        mockMvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(body))
                .andExpect(status().isOk())
                .andExpect(content().string(body));
    }

    @Test
    void doFilter_refusesABodyOneByteOverTheLimitWithTheStandardErrorResponse() throws Exception {
        String body = "a".repeat((int) LIMIT + 1);

        String responseBody = mockMvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(body))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value(HttpStatus.CONTENT_TOO_LARGE.getReasonPhrase()))
                .andExpect(jsonPath("$.message").value(ErrorMessages.PAYLOAD_TOO_LARGE))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(objectMapper.readValue(responseBody, ErrorResponse.class))
                .isEqualTo(new ErrorResponse(
                        NOW, 413, HttpStatus.CONTENT_TOO_LARGE.getReasonPhrase(), ErrorMessages.PAYLOAD_TOO_LARGE));
    }

    @Test
    void doFilter_doesNotApplyTheLimitToMultipartBodies() throws Exception {
        byte[] body = new byte[200_000];
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.setContentType("multipart/form-data; boundary=----probe");
        request.setContent(body);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicLong bytesRead = new AtomicLong();

        filter.doFilter(request, response, (servletRequest, servletResponse) ->
                bytesRead.set(((HttpServletRequest) servletRequest).getInputStream().readAllBytes().length));

        assertThat(bytesRead.get()).isEqualTo(body.length);
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void doFilter_refusesAnOversizedBodyThatDeclaresNoContentLength() throws Exception {
        byte[] body = new byte[(int) LIMIT + 1];
        MockHttpServletRequest delegate = new MockHttpServletRequest("POST", PATH);
        delegate.setContentType(MediaType.APPLICATION_JSON_VALUE);
        delegate.setContent(body);
        HttpServletRequest chunked = new HttpServletRequestWrapper(delegate) {

            @Override
            public int getContentLength() {
                return -1;
            }

            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(chunked, response, readingChain());

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(objectMapper.readValue(response.getContentAsString(), ErrorResponse.class))
                .isEqualTo(new ErrorResponse(
                        NOW, 413, HttpStatus.CONTENT_TOO_LARGE.getReasonPhrase(), ErrorMessages.PAYLOAD_TOO_LARGE));
    }

    @Test
    void doFilter_stopsReadingAsSoonAsTheStreamedCountPassesTheLimit() throws Exception {
        byte[] body = new byte[10 * (int) LIMIT];
        MockHttpServletRequest delegate = new MockHttpServletRequest("POST", PATH);
        delegate.setContentType(MediaType.APPLICATION_JSON_VALUE);
        delegate.setContent(body);
        HttpServletRequest chunked = new HttpServletRequestWrapper(delegate) {

            @Override
            public int getContentLength() {
                return -1;
            }

            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicLong bytesRead = new AtomicLong();

        filter.doFilter(chunked, response, (servletRequest, servletResponse) -> {
            HttpServletRequest request = (HttpServletRequest) servletRequest;
            ServletInputStream stream = request.getInputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                bytesRead.addAndGet(read);
            }
        });

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(bytesRead.get())
                .as("the filter must abort near the ceiling, not after buffering the whole body")
                .isLessThan(body.length)
                .isLessThanOrEqualTo(LIMIT);
    }

    private static FilterChain readingChain() {
        return (servletRequest, servletResponse) ->
                ((HttpServletRequest) servletRequest).getInputStream().readAllBytes();
    }

    @RestController
    static final class EchoController {

        @PostMapping(value = PATH, consumes = MediaType.TEXT_PLAIN_VALUE)
        String echo(@RequestBody String body) {
            return body;
        }
    }
}
