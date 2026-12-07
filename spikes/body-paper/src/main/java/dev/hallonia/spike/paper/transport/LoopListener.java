package dev.hallonia.spike.paper.transport;

import com.sun.net.httpserver.HttpServer;
import dev.hallonia.spike.core.loop.LoopAddress;
import dev.hallonia.spike.core.loop.McpEndpoint;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The loop's HTTP listener: the JDK's {@code com.sun.net.httpserver} (module {@code jdk.httpserver}; loop contract,
 * section 7), bound to 127.0.0.1 and no other address. Calls run on threads of its own (G-08: never the game's).
 */
public final class LoopListener {
    /**
     * Hallonia's own number: enough for a waiting call, the call that replaces it and a few quick ones besides. A wait
     * call blocks its thread for up to the wait timer, so the listener's own dispatch thread must never run a call.
     */
    private static final int CALL_THREADS = 8;
    /** The operating system's queue of connections not yet taken; 0 lets the JDK choose. */
    private static final int BACKLOG = 0;

    private final HttpServer server;
    private final ExecutorService calls;

    private LoopListener(HttpServer server, ExecutorService calls) {
        this.server = server;
        this.calls = calls;
    }

    /** @throws IOException if the port cannot be opened, for example because it is in use */
    public static LoopListener open(McpEndpoint endpoint) throws IOException {
        InetAddress loopback = InetAddress.getByName(LoopAddress.HOST);
        HttpServer server = HttpServer.create(new InetSocketAddress(loopback, endpoint.port()), BACKLOG);
        ExecutorService calls = Executors.newFixedThreadPool(CALL_THREADS, namedDaemonThreads());
        server.createContext("/", new McpHttpHandler(endpoint, new GsonJson()));
        server.setExecutor(calls);
        server.start();
        return new LoopListener(server, calls);
    }

    /** Stops at once: open calls are cut off, and their threads let go. */
    public void close() {
        server.stop(0);
        calls.shutdownNow();
    }

    private static ThreadFactory namedDaemonThreads() {
        AtomicInteger made = new AtomicInteger();
        return work -> {
            Thread thread = new Thread(work, "hallonia-ai-loop-" + made.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
