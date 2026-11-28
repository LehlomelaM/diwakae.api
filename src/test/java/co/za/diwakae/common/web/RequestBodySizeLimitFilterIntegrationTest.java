package co.za.diwakae.common.web;

import co.za.diwakae.common.ErrorMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * End-to-end proof that the ceiling produces the published 413 through a real endpoint, the real
 * filter chain (including Spring Security) and the real exception handler — not just through the
 * filter in isolation. The request declares no {@code Content-Length}, which is the chunked case
 * the old header-only interceptor missed: the limit can only take effect while the body streams.
 */
@ActiveProfiles("dev")
@SpringBootTest
class RequestBodySizeLimitFilterIntegrationTest {

    private static final String PUBLIC_ENDPOINT = "/api/auth/login";
    private static final int OVERSIZED_BODY_BYTES = 70_000;

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                // A MOCK environment never starts a container, so Boot's filter registration is
                // not applied to MockMvc. Add the bean explicitly to exercise the real chain.
                .addFilters(context.getBean(RequestBodySizeLimitFilter.class))
                .apply(springSecurity())
                .build();
    }

    @Test
    void oversizedBodyWithoutContentLength_returns413WithTheStandardErrorBody() throws Exception {
        MvcResult result = mockMvc.perform(post(PUBLIC_ENDPOINT).with(chunkedJsonBody())).andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus())
                .as("unexpected status; body was: %s", responseBody)
                .isEqualTo(413);
        assertThat(responseBody)
                .contains("\"status\":413")
                .contains(HttpStatus.CONTENT_TOO_LARGE.getReasonPhrase())
                .contains(ErrorMessages.PAYLOAD_TOO_LARGE);
    }

    /**
     * Replaces MockMvc's request with one that reports no content length, the way a chunked upload
     * does, while carrying an oversized body. MockMvc's default request always derives a length
     * from its content, which would take the filter's declared-length fast path instead.
     */
    private static RequestPostProcessor chunkedJsonBody() {
        String body = "{\"email\":\"" + "a".repeat(OVERSIZED_BODY_BYTES) + "\",\"password\":\"x\"}";
        return request -> {
            MockHttpServletRequest chunked = new MockHttpServletRequest(
                    request.getServletContext(), "POST", PUBLIC_ENDPOINT) {

                @Override
                public int getContentLength() {
                    return -1;
                }

                @Override
                public long getContentLengthLong() {
                    return -1;
                }
            };
            chunked.setContentType(MediaType.APPLICATION_JSON_VALUE);
            chunked.setContent(body.getBytes(StandardCharsets.UTF_8));
            chunked.addHeader(HttpHeaders.TRANSFER_ENCODING, "chunked");
            return chunked;
        };
    }
}
