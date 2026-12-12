package com.lalo.shared.internal.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.lalo.shared.CommonErrorCode;
import jakarta.servlet.ServletInputStream;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

class LimitedBodyRequestTests {
    private static final URI PROBLEM_BASE = URI.create("https://docs.lalo.example/errors/");
    private final RequestBodyLimitFilter filter =
            new RequestBodyLimitFilter(new ApiProperties(PROBLEM_BASE, DataSize.ofBytes(4)));

    @ParameterizedTest
    @ValueSource(longs = {0, Integer.MAX_VALUE})
    void rejectsLimitsThatCannotSupportTheExtraByte(long bytes) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ApiProperties(PROBLEM_BASE, DataSize.ofBytes(bytes)))
                .withMessageContaining("lalo.api.max-request-body");
    }

    @Test
    void rejectsAnOversizedDeclarationWithoutOpeningTheBody() {
        var request = new MockHttpServletRequest() {
            @Override
            public long getContentLengthLong() {
                return 1L + Integer.MAX_VALUE;
            }

            @Override
            public ServletInputStream getInputStream() {
                throw new AssertionError("The filter must not read the body");
            }
        };
        assertRejectedBeforeHandler(request);
    }

    @Test
    void stopsAfterTheFirstExcessByte() throws Exception {
        var request = unknownLength("123456789");
        assertRejectedBeforeHandler(request);
        assertThat(request.getInputStream().readAllBytes()).isEqualTo("6789".getBytes(UTF_8));
    }

    @Test
    void preservesEveryByteAtTheLimit() throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(unknownLength("abé"), new MockHttpServletResponse(), chain);
        var accepted = chain.getRequest();
        var stream = accepted.getInputStream();
        assertThat(stream.isReady()).isTrue();
        assertThat(stream.isFinished()).isFalse();
        assertThat(stream.read()).isEqualTo((int) 'a');
        assertThat(accepted.getInputStream().readAllBytes()).isEqualTo("bé".getBytes(UTF_8));
        assertThat(stream.isFinished()).isTrue();
        assertThatIllegalStateException().isThrownBy(accepted::getReader);
    }

    @Test
    void readerDecodesTheAcceptedBytesAsUtf8() throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(unknownLength("éé"), new MockHttpServletResponse(), chain);
        var accepted = chain.getRequest();
        assertThat(accepted.getReader().readLine()).isEqualTo("éé");
        assertThat(accepted.getReader().readLine()).isNull();
        assertThatIllegalStateException().isThrownBy(accepted::getInputStream);
    }

    private static MockHttpServletRequest unknownLength(String value) {
        var request = new MockHttpServletRequest() {
            @Override
            public int getContentLength() {
                return -1;
            }
        };
        request.setContent(value.getBytes(UTF_8));
        return request;
    }

    private void assertRejectedBeforeHandler(MockHttpServletRequest request) {
        var chain = new MockFilterChain();
        assertThatExceptionOfType(PayloadTooLargeException.class)
                .isThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), chain))
                .satisfies(failure -> assertThat(failure.errorCode()).isSameAs(CommonErrorCode.PAYLOAD_TOO_LARGE));
        assertThat(chain.getRequest()).isNull();
    }
}
