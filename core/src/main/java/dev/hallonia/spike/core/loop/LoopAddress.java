package dev.hallonia.spike.core.loop;

/**
 * Where the loop's endpoint answers (loop contract, section 7): the IPv4 loopback address only, never {@code ::1} or
 * every address, and the path of the MCP specification's examples.
 */
public final class LoopAddress {
    /** The MCP specification asks a local server to bind to 127.0.0.1 (the MCP specification, Streamable HTTP transport, security warning). */
    public static final String HOST = "127.0.0.1";
    public static final String PATH = "/mcp";

    private LoopAddress() {
    }
}
