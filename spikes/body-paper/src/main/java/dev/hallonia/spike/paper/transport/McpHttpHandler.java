package dev.hallonia.spike.paper.transport;

import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import dev.hallonia.spike.core.loop.HttpRules;
import dev.hallonia.spike.core.loop.McpEndpoint;
import dev.hallonia.spike.core.loop.RpcReply;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.OptionalInt;

/**
 * Moves one request's bytes between the socket and the core (a humble object): every rule and every answer is the
 * core's ({@link McpEndpoint}). Runs on the listener's own threads and touches nothing of the game.
 */
final class McpHttpHandler implements HttpHandler {
    /** {@code sendResponseHeaders}: a length of -1 sends no body. */
    private static final long NO_BODY = -1L;

    private final McpEndpoint endpoint;
    private final GsonJson json;

    McpHttpHandler(McpEndpoint endpoint, GsonJson json) {
        this.endpoint = endpoint;
        this.json = json;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            OptionalInt refusal = endpoint.refusal(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Origin"), exchange.getRequestHeaders().getFirst("Host"));
            if (refusal.isPresent()) {
                refuse(exchange, refusal.getAsInt());
                return;
            }
            String declared = exchange.getRequestHeaders().getFirst("Content-Length");
            if (declared != null && endpoint.bodyTooLarge(parsedLength(declared))) {
                refuse(exchange, HttpRules.CONTENT_TOO_LARGE);
                return;
            }
            byte[] body = readAtMost(exchange.getRequestBody(), endpoint.longestBody() + 1);
            if (endpoint.bodyTooLarge(body.length)) {
                refuse(exchange, HttpRules.CONTENT_TOO_LARGE);
                return;
            }
            send(exchange, replyTo(new String(body, StandardCharsets.UTF_8)));
        }
    }

    private RpcReply replyTo(String text) {
        Object message;
        try {
            message = json.parse(text);
        } catch (JsonParseException notJson) {
            return endpoint.unreadable();
        }
        return endpoint.reply(message);
    }

    private void send(HttpExchange exchange, RpcReply reply) throws IOException {
        if (reply.body() == null) {
            exchange.sendResponseHeaders(reply.status(), NO_BODY);
            return;
        }
        byte[] bytes = json.write(reply.body()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(reply.status(), bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void refuse(HttpExchange exchange, int status) throws IOException {
        if (status == HttpRules.METHOD_NOT_ALLOWED) {
            exchange.getResponseHeaders().set("Allow", HttpRules.ALLOWED_METHOD);
        }
        exchange.sendResponseHeaders(status, NO_BODY);
    }

    /** A length that is not a number is taken as too large: such a request is not read. */
    private static long parsedLength(String declared) {
        try {
            return Long.parseLong(declared.trim());
        } catch (NumberFormatException notANumber) {
            return Long.MAX_VALUE;
        }
    }

    private static byte[] readAtMost(InputStream in, long limit) throws IOException {
        return in.readNBytes((int) limit);
    }
}
