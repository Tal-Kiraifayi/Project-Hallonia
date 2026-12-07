package dev.hallonia.spike.core.loop;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The checks every request meets before its body is read (loop contract, section 7), as pure functions. The first that
 * fails gives the status, and the request is answered with no body.
 */
public final class HttpRules {
    public static final int FORBIDDEN = 403;
    public static final int NOT_FOUND = 404;
    /** RFC 9110, 15.5.6: a 405 names the methods the resource takes, in {@code Allow}. */
    public static final int METHOD_NOT_ALLOWED = 405;
    public static final String ALLOWED_METHOD = "POST";
    public static final int CONTENT_TOO_LARGE = 413;
    /** Contract, section 7: the largest call is under 1 KiB. */
    public static final long LONGEST_BODY_BYTES = 64L * 1024L;
    private static final Set<String> LOOPBACK_ORIGIN_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]");

    private final Set<String> acceptedHosts;

    public HttpRules(int port) {
        this.acceptedHosts = Set.of(LoopAddress.HOST + ":" + port, "localhost:" + port);
    }

    /**
     * The status a request is refused with, or empty if it may be read: a foreign {@code Origin} or a wrong {@code Host}
     * (403), another path (404), a method other than POST (405). {@code origin} and {@code host} are {@code null} when
     * the header is not sent.
     */
    public OptionalInt refusal(String method, String path, String origin, String host) {
        if (!originAllowed(origin) || !hostAllowed(host)) {
            return OptionalInt.of(FORBIDDEN);
        }
        if (!LoopAddress.PATH.equals(path)) {
            return OptionalInt.of(NOT_FOUND);
        }
        if (!ALLOWED_METHOD.equals(method)) {
            return OptionalInt.of(METHOD_NOT_ALLOWED);
        }
        return OptionalInt.empty();
    }

    /**
     * No {@code Origin} (an app, not a browser page), or one whose host is a loopback name, on any port. MCP Streamable
     * HTTP: a server must validate {@code Origin} (the MCP specification, Streamable HTTP transport, security warning). Hosts are compared without regard to case (RFC 3986,
     * 3.2.2).
     */
    public static boolean originAllowed(String origin) {
        if (origin == null) {
            return true;
        }
        try {
            String host = new URI(origin).getHost();
            return host != null && LOOPBACK_ORIGIN_HOSTS.contains(host.toLowerCase(Locale.ROOT));
        } catch (URISyntaxException notAnOrigin) {
            return false;
        }
    }

    /** {@code 127.0.0.1:<port>} or {@code localhost:<port>}: closes DNS rebinding for a request with no {@code Origin}. */
    public boolean hostAllowed(String host) {
        return host != null && acceptedHosts.contains(host.toLowerCase(Locale.ROOT));
    }

    /** Over 64 KiB is refused with 413 and not read. */
    public static boolean bodyTooLarge(long bytes) {
        return bytes > LONGEST_BODY_BYTES;
    }
}
