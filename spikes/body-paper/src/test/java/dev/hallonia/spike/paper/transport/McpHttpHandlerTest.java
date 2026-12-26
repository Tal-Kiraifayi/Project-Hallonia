package dev.hallonia.spike.paper.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;
import dev.hallonia.spike.core.loop.McpEndpoint;
import dev.hallonia.spike.core.loop.McpProtocol;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * How the handler moves one request's bytes (loop contract, section 7): the rules and answers are the core's, so each
 * test here is a rule about what is read, what status and length are sent, and which header. An in-memory exchange
 * stands in for the socket; no server runs. A valid request is a POST to /mcp with {@code Host: localhost:25580} and
 * no {@code Origin}; the handler asks for nothing else (not Content-Type, Accept or the protocol version).
 */
class McpHttpHandlerTest {
    private static final int PORT = 25580;

    private final GsonJson json = new GsonJson();
    private final McpHttpHandler handler = new McpHttpHandler(
            new McpEndpoint(PORT, new McpProtocol(List.of(), List.of(), "test", json, line -> { })), json);

    /**
     * McpHttpHandler.java:84: "A length that is not a number is taken as too large: such a request is not read"; the
     * contract (docs/epic-0-loop-contract.md:286): a body over 64 KiB is refused with 413 and not read.
     */
    @Test
    void aContentLengthThatIsNotANumberIsRefusedWith413AndTheBodyIsNotRead() throws IOException {
        FakeExchange exchange = FakeExchange.post("toy", "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}");

        handler.handle(exchange);

        assertEquals(413, exchange.status);
        assertEquals(-1L, exchange.length);
        assertFalse(exchange.bodyWasRequested, "the body was read for a length that is not a number");
    }

    /**
     * RpcReply.java:8: "a notification or a response the server accepts is answered 202 with no body";
     * McpHttpHandler.java:20: "a length of -1 sends no body".
     */
    @Test
    void aNotificationIsAnsweredWith202AndALengthOfMinusOneAndNoBodyByte() throws IOException {
        String notification = "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}";
        FakeExchange exchange = FakeExchange.post(
                String.valueOf(notification.getBytes(StandardCharsets.UTF_8).length), notification);

        handler.handle(exchange);

        assertEquals(202, exchange.status);
        assertEquals(-1L, exchange.length);
        assertEquals(0, exchange.written.size());
    }

    /**
     * HttpRules.java:16: "a 405 names the methods the resource takes, in {@code Allow}"; the contract
     * (docs/epic-0-loop-contract.md:289): a GET for an event stream is refused with 405.
     */
    @Test
    void aGetIsRefusedWith405AndAllowNamesPost() throws IOException {
        FakeExchange exchange = FakeExchange.get();

        handler.handle(exchange);

        assertEquals(405, exchange.status);
        assertEquals("POST", exchange.responseHeaders.getFirst("Allow"));
    }

    /** An in-memory exchange: it records what the handler sends, and notes whether the body was asked for. */
    private static final class FakeExchange extends HttpExchange {
        private final String method;
        private final Headers requestHeaders = new Headers();
        private final Headers responseHeaders = new Headers();
        private final byte[] requestBody;
        private final ByteArrayOutputStream written = new ByteArrayOutputStream();
        private boolean bodyWasRequested;
        private int status;
        private long length = -2L;

        private FakeExchange(String method, String contentLength, String body) {
            this.method = method;
            this.requestBody = body.getBytes(StandardCharsets.UTF_8);
            requestHeaders.set("Host", "localhost:" + PORT);
            if (contentLength != null) {
                requestHeaders.set("Content-Length", contentLength);
            }
        }

        static FakeExchange post(String contentLength, String body) {
            return new FakeExchange("POST", contentLength, body);
        }

        static FakeExchange get() {
            return new FakeExchange("GET", null, "");
        }

        @Override
        public Headers getRequestHeaders() {
            return requestHeaders;
        }

        @Override
        public Headers getResponseHeaders() {
            return responseHeaders;
        }

        @Override
        public URI getRequestURI() {
            return URI.create("/mcp");
        }

        @Override
        public String getRequestMethod() {
            return method;
        }

        @Override
        public HttpContext getHttpContext() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }

        @Override
        public InputStream getRequestBody() {
            bodyWasRequested = true;
            return new ByteArrayInputStream(requestBody);
        }

        @Override
        public OutputStream getResponseBody() {
            return written;
        }

        @Override
        public void sendResponseHeaders(int rCode, long responseLength) {
            status = rCode;
            length = responseLength;
        }

        @Override
        public InetSocketAddress getRemoteAddress() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int getResponseCode() {
            return status;
        }

        @Override
        public InetSocketAddress getLocalAddress() {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getProtocol() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Object getAttribute(String name) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setAttribute(String name, Object value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setStreams(InputStream i, OutputStream o) {
            throw new UnsupportedOperationException();
        }

        @Override
        public HttpPrincipal getPrincipal() {
            throw new UnsupportedOperationException();
        }
    }
}
