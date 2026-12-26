package dev.hallonia.spike.paper.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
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

    /**
     * McpHttpHandler.java:16: "every rule and every answer is the core's"; McpProtocol.java:12-13 (JSON-RPC 2.0,
     * ping) and McpProtocolTest.java:127: a ping is answered with an empty result and the same id. The handler's
     * part: the body is read as UTF-8, and the length sent is the byte count of the answer
     * (McpHttpHandler.java:69-71), not its character count. It catches a character count used as the length, and a
     * lost body.
     */
    @Test
    void aPingWithANonAsciiIdIsAnsweredWith200AndTheSameIdAndALengthOfTheBytesWritten() throws IOException {
        String ping = "{\"jsonrpc\":\"2.0\",\"id\":\"\u96ea\",\"method\":\"ping\"}";
        FakeExchange exchange = FakeExchange.post(
                String.valueOf(ping.getBytes(StandardCharsets.UTF_8).length), ping);

        handler.handle(exchange);

        assertEquals(200, exchange.status);
        assertEquals(Map.of("jsonrpc", "2.0", "id", "\u96ea", "result", Map.of()), writtenMessage(exchange));
        assertTrue(exchange.written.size() > 0, "no body byte was written");
        assertEquals((long) exchange.written.size(), exchange.length);
    }

    /**
     * GsonJson.java:19: "a JSON-RPC id comes back as it was sent, however large" (JSON-RPC 2.0, section 4). An id two
     * beyond Long.MAX_VALUE is read as a BigInteger and written back whole. It catches precision lost across the
     * adapter.
     */
    @Test
    void aPingWithAnIdBeyondALongIsAnsweredWithTheSameId() throws IOException {
        String ping = "{\"jsonrpc\":\"2.0\",\"id\":9223372036854775809,\"method\":\"ping\"}";
        FakeExchange exchange = FakeExchange.post(
                String.valueOf(ping.getBytes(StandardCharsets.UTF_8).length), ping);

        handler.handle(exchange);

        assertEquals(200, exchange.status);
        assertEquals(new BigInteger("9223372036854775809"), writtenMessage(exchange).get("id"));
    }

    /**
     * GsonJson.java:18: unquoted names are refused; McpProtocol.java:105-107: a body that is not JSON is the parse
     * error, answered 400 with code -32700 (JSON-RPC 2.0, section 5.1) and an id of null, because the id could not be
     * read. The codec reads a whole number as a Long, so the code is compared exactly.
     */
    @Test
    void aBodyWithAnUnquotedNameIsAParseErrorWith400AndANullId() throws IOException {
        String body = "{toy:1}";
        FakeExchange exchange = FakeExchange.post(String.valueOf(body.length()), body);

        handler.handle(exchange);

        Map<String, Object> message = writtenMessage(exchange);
        assertEquals(400, exchange.status);
        assertEquals(Long.valueOf(-32700L), ((Map<?, ?>) message.get("error")).get("code"));
        assertTrue(message.containsKey("id"), "the answer has no id member");
        assertNull(message.get("id"));
    }

    /** The answer the handler wrote, decoded as UTF-8 and parsed as the client would read it. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> writtenMessage(FakeExchange exchange) {
        return (Map<String, Object>) json.parse(exchange.written.toString(StandardCharsets.UTF_8));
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
