package com.lalo.shared.internal.web;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;

/** Buffer a bounded body once for the request limit, fingerprint and blocking MVC readers. */
public final class LimitedBodyRequest extends HttpServletRequestWrapper {
    private final byte[] bytes;
    private final BodyStream stream;
    private boolean streamRequested;
    private @Nullable BufferedReader reader;

    LimitedBodyRequest(HttpServletRequest request, int maxBytes) throws IOException {
        super(request);
        var input = request.getInputStream();
        bytes = input.isFinished() ? new byte[0] : input.readNBytes(maxBytes + 1);
        if (bytes.length > maxBytes) {
            throw new PayloadTooLargeException();
        }
        stream = new BodyStream(bytes);
    }

    /** The limit filter has already checked the declared length or buffered the chunked body. */
    public static HttpServletRequest buffer(HttpServletRequest request) throws IOException {
        return request.getContentLengthLong() < 0
                ? request
                : new LimitedBodyRequest(request, Math.toIntExact(request.getContentLengthLong()));
    }

    public byte[] body() {
        return bytes;
    }

    @Override
    public ServletInputStream getInputStream() {
        if (reader != null) {
            throw new IllegalStateException("The request reader is already in use.");
        }
        streamRequested = true;
        return stream;
    }

    @Override
    public BufferedReader getReader() throws IOException {
        if (streamRequested) {
            throw new IllegalStateException("The request stream is already in use.");
        }
        if (reader == null) {
            var encoding = getCharacterEncoding();
            reader = new BufferedReader(
                    new InputStreamReader(stream, encoding == null ? StandardCharsets.UTF_8.name() : encoding));
        }
        return reader;
    }

    private static final class BodyStream extends ServletInputStream {
        private final ByteArrayInputStream body;

        BodyStream(byte[] bytes) {
            body = new ByteArrayInputStream(bytes);
        }

        @Override
        public int read() {
            return body.read();
        }

        @Override
        public int read(byte[] bytes, int offset, int length) {
            return body.read(bytes, offset, length);
        }

        @Override
        public int available() {
            return body.available();
        }

        @Override
        public boolean isFinished() {
            return available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
            throw new IllegalStateException("This request uses blocking reads.");
        }
    }
}
