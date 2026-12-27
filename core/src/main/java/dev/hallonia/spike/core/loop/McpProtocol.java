package dev.hallonia.spike.core.loop;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The MCP methods the endpoint answers, as JSON-RPC 2.0 on plain maps (loop contract, section 7; decision record 6):
 * {@code initialize}, {@code notifications/initialized}, {@code ping}, {@code tools/list} and {@code tools/call}. Any
 * other method, {@code server/discover} among them, is "method not found", so a client falls back to {@code 2025-11-25}.
 */
public final class McpProtocol {
    public static final String PROTOCOL_REVISION = "2025-11-25";
    /** Contract N1: one name for the server in every package. */
    public static final String SERVER_NAME = "hallonia";
    /** JSON-RPC 2.0, section 4: the version every request names. */
    static final String JSONRPC_VERSION = "2.0";
    /** JSON-RPC 2.0, section 5.1. */
    static final int PARSE_ERROR = -32700;
    static final int INVALID_REQUEST = -32600;
    static final int METHOD_NOT_FOUND = -32601;
    /** MCP 2025-11-25, tools: an unknown tool is a protocol error with this code. */
    static final int INVALID_PARAMS = -32602;
    static final int INTERNAL_ERROR = -32603;

    private final Map<String, Tool> tools = new HashMap<>();
    private final List<Map<String, Object>> toolEntries;
    private final String serverVersion;
    private final JsonWriter json;
    private final Consumer<String> log;
    private final Consumer<Object> clientConnected;
    private final Runnable heardFrom;
    private final Runnable heardAStop;

    /** With no one told when an app connects: for the tests of the protocol alone. */
    public McpProtocol(List<Tool> tools, List<Map<String, Object>> toolEntries, String serverVersion, JsonWriter json,
                       Consumer<String> log) {
        this(tools, toolEntries, serverVersion, json, log, clientInfo -> { });
    }

    /**
     * @param toolEntries the tool list's entries as {@link ToolEntries#served} gives them
     * @param log where a line goes for a call that failed; the core has no logger of its own
     * @param clientConnected told the {@code clientInfo} of each {@code initialize}, as the app sent it, before it is
     *     answered: the decision log's {@code client_connected} line (loop contract, section 5; {@link
     *     Loop#clientConnected})
     */
    public McpProtocol(List<Tool> tools, List<Map<String, Object>> toolEntries, String serverVersion, JsonWriter json,
                       Consumer<String> log, Consumer<Object> clientConnected) {
        this(tools, toolEntries, serverVersion, json, log, clientConnected, () -> { });
    }

    /**
     * @param heardFrom told as each message arrives, before anything is read from it: the app's contact, whatever the
     *     message is and whether or not it can be answered ({@link Loop#heardFrom})
     */
    public McpProtocol(List<Tool> tools, List<Map<String, Object>> toolEntries, String serverVersion, JsonWriter json,
                       Consumer<String> log, Consumer<Object> clientConnected, Runnable heardFrom) {
        this(tools, toolEntries, serverVersion, json, log, clientConnected, heardFrom, heardFrom);
    }

    /**
     * As above; {@code heardAStop} is told instead of {@code heardFrom} for a message that is a call of the {@code stop}
     * tool: it is contact for the count of leaving, but it asks for no return ({@link Loop#heardAStop}). Decided here,
     * once, before anything runs.
     */
    public McpProtocol(List<Tool> tools, List<Map<String, Object>> toolEntries, String serverVersion, JsonWriter json,
                       Consumer<String> log, Consumer<Object> clientConnected, Runnable heardFrom,
                       Runnable heardAStop) {
        this.heardFrom = heardFrom;
        this.heardAStop = heardAStop;
        tools.forEach(tool -> this.tools.put(tool.name(), tool));
        this.toolEntries = List.copyOf(toolEntries);
        this.serverVersion = serverVersion;
        this.json = json;
        this.log = log;
        this.clientConnected = clientConnected;
    }

    /** The reply to one message, parsed from the request's body. */
    public RpcReply handle(Object message) {
        (isAStopCall(message) ? heardAStop : heardFrom).run();
        if (!(message instanceof Map<?, ?> request)) {
            // MCP Streamable HTTP, 2025-11-25: a POST body is one JSON-RPC message; a batch is not accepted.
            return RpcReply.refused(error(null, INVALID_REQUEST, "Invalid Request"));
        }
        if (!request.containsKey("id")) {
            return RpcReply.accepted();
        }
        Object id = request.get("id");
        if (!isAnId(id)) {
            // MCP 2025-11-25, base protocol: an id is a string or an integer, not null. JSON-RPC 2.0, section 5: an id
            // that cannot be read is answered with none. Nothing runs.
            return RpcReply.refused(error(null, INVALID_REQUEST, "Invalid Request"));
        }
        if (!JSONRPC_VERSION.equals(request.get("jsonrpc"))) {
            // JSON-RPC 2.0, section 4: "jsonrpc" MUST be exactly "2.0". Nothing runs for anything else.
            return RpcReply.refused(error(id, INVALID_REQUEST, "Invalid Request"));
        }
        if (!(request.get("method") instanceof String method)) {
            boolean isAResponse = request.containsKey("result") || request.containsKey("error");
            return isAResponse ? RpcReply.accepted() : RpcReply.refused(error(id, INVALID_REQUEST, "Invalid Request"));
        }
        try {
            return RpcReply.answer(answer(id, method, request.get("params")));
        } catch (RuntimeException failed) {
            log.accept(LoopLines.callFailed(whatWasCalled(method, request.get("params")), failed.toString()));
            return RpcReply.answer(error(id, INTERNAL_ERROR, "Internal error"));
        }
    }

    /** True for a {@code tools/call} of the {@code stop} tool, however the rest of the message reads. */
    private static boolean isAStopCall(Object message) {
        return message instanceof Map<?, ?> request && "tools/call".equals(request.get("method"))
                && request.get("params") instanceof Map<?, ?> params && Tool.STOP.equals(params.get("name"));
    }

    /** Text, or a whole number of any size the reader gave. */
    private static boolean isAnId(Object id) {
        return id instanceof String || id instanceof Long || id instanceof Integer || id instanceof Short
                || id instanceof Byte || id instanceof BigInteger;
    }

    /** The tool's name for a tool call, else the method's. */
    private static String whatWasCalled(String method, Object params) {
        if (params instanceof Map<?, ?> asked && asked.get("name") instanceof String tool) {
            return tool;
        }
        return method;
    }

    /** A body that is not JSON. */
    public static RpcReply parseError() {
        return RpcReply.refused(error(null, PARSE_ERROR, "Parse error"));
    }

    private Map<String, Object> answer(Object id, String method, Object params) {
        return switch (method) {
            case "initialize" -> {
                clientConnected.accept(params instanceof Map<?, ?> asked ? asked.get("clientInfo") : null);
                yield result(id, initialized());
            }
            case "ping" -> result(id, Map.of());
            case "tools/list" -> result(id, Map.of("tools", toolEntries));
            case "tools/call" -> call(id, params);
            default -> error(id, METHOD_NOT_FOUND, "Method not found");
        };
    }

    private Map<String, Object> initialized() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", PROTOCOL_REVISION);
        result.put("capabilities", Map.of("tools", Map.of("listChanged", false)));
        result.put("serverInfo", Map.of("name", SERVER_NAME, "version", serverVersion));
        return result;
    }

    private Map<String, Object> call(Object id, Object params) {
        Optional<Tool> tool = Optional.empty();
        Map<String, Object> arguments = Map.of();
        if (params instanceof Map<?, ?> asked && asked.get("name") instanceof String name) {
            tool = Optional.ofNullable(tools.get(name));
            arguments = argumentsOf(asked);
        }
        if (tool.isEmpty()) {
            return error(id, INVALID_PARAMS, "Unknown tool");
        }
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("type", "text");
        text.put("text", json.write(tool.get().answer().apply(arguments)));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", List.of(text));
        result.put("isError", false);
        return result(id, result);
    }

    /**
     * MCP 2025-11-25, tools: a call's {@code arguments} are an object. Anything else, or none, is read as no arguments,
     * so the tool answers by its own checks (for {@code give_order}, an event it does not know).
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> argumentsOf(Map<?, ?> params) {
        Map<String, Object> arguments = new HashMap<>();
        if (params.get("arguments") instanceof Map<?, ?> given) {
            given.forEach((key, value) -> {
                if (key instanceof String name) {
                    arguments.put(name, value);
                }
            });
        }
        return arguments;
    }

    private static Map<String, Object> result(Object id, Map<String, Object> result) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("jsonrpc", "2.0");
        reply.put("id", id);
        reply.put("result", result);
        return reply;
    }

    private static Map<String, Object> error(Object id, int code, String message) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("jsonrpc", "2.0");
        reply.put("id", id);
        reply.put("error", Map.of("code", code, "message", message));
        return reply;
    }
}
