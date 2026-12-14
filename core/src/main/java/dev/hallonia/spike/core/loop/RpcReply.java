package dev.hallonia.spike.core.loop;

import java.util.Map;

/** The HTTP status and the JSON-RPC message to send back; {@code body} is {@code null} for no body. */
public record RpcReply(int status, Map<String, Object> body) {
    public static final int OK = 200;
    /** MCP Streamable HTTP: a notification or a response the server accepts is answered 202 with no body. */
    public static final int ACCEPTED = 202;
    /** MCP Streamable HTTP: input the server cannot accept gets an HTTP error status, such as 400. */
    public static final int BAD_REQUEST = 400;

    static RpcReply answer(Map<String, Object> body) {
        return new RpcReply(OK, body);
    }

    static RpcReply accepted() {
        return new RpcReply(ACCEPTED, null);
    }

    static RpcReply refused(Map<String, Object> body) {
        return new RpcReply(BAD_REQUEST, body);
    }
}
