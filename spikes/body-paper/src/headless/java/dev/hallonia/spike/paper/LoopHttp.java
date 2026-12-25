package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * What an AI app does to the loop's endpoint, for the checks: HTTP requests written by hand on a socket, so a check can
 * send any {@code Host} it likes (the JDK's HTTP client will not), and connections to an address. Every call runs on a
 * thread of its own and is looked at on later ticks: a check never blocks the main server thread on the endpoint, which
 * needs that thread for {@code get_status}.
 */
final class LoopHttp {
    /** @param millis how long the call took, from just before it was sent to its answer read */
    record Answer(int status, Map<String, String> headers, String body, long millis) {
        Answer timed(long startedNanos) {
            return new Answer(status, headers, body, (System.nanoTime() - startedNanos) / 1_000_000L);
        }
    }

    /** One request. {@code origin} is null for none. With {@code sendBody} false only the headers are sent. */
    record Request(String method, String host, String origin, byte[] body, boolean sendBody) {
    }

    private static final ExecutorService THREADS = Executors.newCachedThreadPool(work -> {
        Thread thread = new Thread(work, "loop-check-client");
        thread.setDaemon(true);
        return thread;
    });
    /** Longer than the wait timer (45 seconds at most), so a wait call is never cut by the client. */
    private static final int READ_LIMIT_MILLIS = 60_000;
    private static final int CONNECT_LIMIT_MILLIS = 2_000;
    /**
     * Longer than Windows takes to report a refused port: about 2.05 seconds for every address of one machine, measured
     * from Python on 2026-12-25. Java may be told sooner on the loopback.
     */
    private static final int REFUSAL_LIMIT_MILLIS = 5_000;
    static final GsonJson JSON = new GsonJson();

    private LoopHttp() {
    }

    static <T> CompletableFuture<T> inTheBackground(Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, THREADS);
    }

    /** A POST to {@code /mcp} as an app sends it: the right {@code Host}, no {@code Origin}. */
    static Request post(int port, String json) {
        return new Request("POST", "127.0.0.1:" + port, null, json.getBytes(StandardCharsets.UTF_8), true);
    }

    static String toolCall(String tool) {
        return "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool + "\",\"arguments\":{}}}";
    }

    /** A {@code tools/call} with these arguments, as an app writes it. */
    static String toolCall(String tool, Map<String, ?> arguments) {
        return JSON.write(Map.of("jsonrpc", "2.0", "id", 1L, "method", "tools/call",
                "params", Map.of("name", tool, "arguments", arguments)));
    }

    static String ping() {
        return "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"ping\"}";
    }

    static CompletableFuture<Answer> send(int port, Request request) {
        return inTheBackground(() -> sendNow(port, request));
    }

    /** On the caller's thread: only ever from a background thread. */
    static Answer sendNow(int port, Request request) {
        long started = System.nanoTime();
        return exchange(port, request).timed(started);
    }

    private static Answer exchange(int port, Request request) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address("127.0.0.1"), port), CONNECT_LIMIT_MILLIS);
            socket.setSoTimeout(READ_LIMIT_MILLIS);
            OutputStream out = socket.getOutputStream();
            StringBuilder head = new StringBuilder()
                    .append(request.method()).append(" /mcp HTTP/1.1\r\n")
                    .append("Host: ").append(request.host()).append("\r\n")
                    .append("Content-Type: application/json\r\n")
                    .append("Accept: application/json, text/event-stream\r\n")
                    .append("Connection: close\r\n");
            if (request.origin() != null) {
                head.append("Origin: ").append(request.origin()).append("\r\n");
            }
            head.append("Content-Length: ").append(request.body().length).append("\r\n\r\n");
            out.write(head.toString().getBytes(StandardCharsets.US_ASCII));
            if (request.sendBody()) {
                out.write(request.body());
            }
            out.flush();
            return read(new BufferedInputStream(socket.getInputStream()));
        } catch (IOException failed) {
            return new Answer(-1, Map.of(), failed.toString(), 0L);
        }
    }

    private static Answer read(InputStream in) throws IOException {
        String statusLine = line(in);
        int status = Integer.parseInt(statusLine.split(" ")[1]);
        Map<String, String> headers = new HashMap<>();
        for (String header = line(in); !header.isEmpty(); header = line(in)) {
            int colon = header.indexOf(':');
            headers.put(header.substring(0, colon).trim().toLowerCase(Locale.ROOT), header.substring(colon + 1).trim());
        }
        String length = headers.get("content-length");
        byte[] body = length != null ? in.readNBytes(Integer.parseInt(length)) : in.readAllBytes();
        return new Answer(status, headers, new String(body, StandardCharsets.UTF_8), 0L);
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int next = in.read(); next != -1 && next != '\n'; next = in.read()) {
            if (next != '\r') {
                bytes.write(next);
            }
        }
        return bytes.toString(StandardCharsets.US_ASCII);
    }

    /** An address written out in full; no name is looked up. */
    static InetAddress address(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (IOException notAnAddress) {
            throw new IllegalArgumentException(literal, notAnAddress);
        }
    }

    /** What a connection attempt came to. Only {@link #REFUSED} shows that nothing takes a connection there. */
    enum Connection {
        /** The connection was taken. */
        TAKEN,
        /** The machine answered that nothing listens: a reset, "connection refused". */
        REFUSED,
        /** No answer within 5 seconds, or an error that is no refusal: a firewall dropping the attempt looks like this. */
        NOT_SHOWN
    }

    /** The attempt's result and, for {@link Connection#NOT_SHOWN}, what was seen. */
    record Attempt(Connection connection, String detail) {
        boolean taken() {
            return connection == Connection.TAKEN;
        }

        /** True only if the connection was refused: the one answer that shows nothing takes a connection there. */
        boolean refused() {
            return connection == Connection.REFUSED;
        }
    }

    /**
     * One connection attempt, told apart three ways: taken, refused, or neither (no answer within 5 seconds, or any other
     * error). A refusal is an answer; a silence is not, as a firewall that drops the attempt is silent too.
     */
    static Attempt connect(InetAddress address, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port), REFUSAL_LIMIT_MILLIS);
            return new Attempt(Connection.TAKEN, "");
        } catch (SocketTimeoutException silent) {
            return new Attempt(Connection.NOT_SHOWN, "no answer within " + REFUSAL_LIMIT_MILLIS + " ms");
        } catch (ConnectException failed) {
            String message = String.valueOf(failed.getMessage()).toLowerCase(Locale.ROOT);
            return message.contains("refused")
                    ? new Attempt(Connection.REFUSED, "")
                    : new Attempt(Connection.NOT_SHOWN, failed.toString());
        } catch (IOException other) {
            return new Attempt(Connection.NOT_SHOWN, other.toString());
        }
    }

    /** The JSON object a tool answered with: the text of the first content item of the JSON-RPC result. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> toolAnswer(Answer answer) {
        Map<String, Object> reply = (Map<String, Object>) JSON.parse(answer.body());
        Map<String, Object> result = (Map<String, Object>) reply.get("result");
        Map<String, Object> text = (Map<String, Object>) ((List<Object>) result.get("content")).getFirst();
        return (Map<String, Object>) JSON.parse((String) text.get("text"));
    }
}
