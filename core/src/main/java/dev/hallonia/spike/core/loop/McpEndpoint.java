package dev.hallonia.spike.core.loop;

import java.util.OptionalInt;

/**
 * What the listener asks of the core for each request: the rules a request meets before it is read, and the reply to
 * the message it carries. The listener only moves bytes (a humble object); everything decided is here.
 */
public final class McpEndpoint {
    private final int port;
    private final HttpRules rules;
    private final McpProtocol protocol;

    public McpEndpoint(int port, McpProtocol protocol) {
        this.port = port;
        this.rules = new HttpRules(port);
        this.protocol = protocol;
    }

    public int port() {
        return port;
    }

    public OptionalInt refusal(String method, String path, String origin, String host) {
        return rules.refusal(method, path, origin, host);
    }

    public boolean bodyTooLarge(long bytes) {
        return HttpRules.bodyTooLarge(bytes);
    }

    public long longestBody() {
        return HttpRules.LONGEST_BODY_BYTES;
    }

    public RpcReply reply(Object message) {
        return protocol.handle(message);
    }

    public RpcReply unreadable() {
        return McpProtocol.parseError();
    }
}
