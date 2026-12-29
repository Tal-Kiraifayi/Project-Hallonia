package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * JSON-RPC dispatch (loop contract, section 7; decision record 6): each method, an unknown one, {@code server/discover},
 * and the tool results. The JSON text of a tool's answer is written by a stand-in writer here, as the adapter's would.
 */
class McpProtocolTest {
    private static final Map<String, Object> SCHEMA = Map.of("type", "object", "properties", Map.of());
    private static final List<Map<String, Object>> FILE = List.of(
            Map.of("name", "wait_for_event", "description", "waits", "inputSchema", SCHEMA),
            Map.of("name", "give_order", "description", "orders", "inputSchema", SCHEMA),
            Map.of("name", "get_status", "description", "status", "inputSchema", SCHEMA),
            Map.of("name", "stop", "description", "stops", "inputSchema", SCHEMA));
    private static final List<Tool> TOOLS = List.of(
            new Tool("wait_for_event", arguments -> Map.of("nothing_yet", true, "companion", "none")),
            new Tool("get_status", arguments -> Map.of("refused", "no_companion")));

    private final List<String> lines = new ArrayList<>();
    private final McpProtocol protocol =
            new McpProtocol(TOOLS, ToolEntries.served(FILE, TOOLS), "0.0.1+test", value -> "JSON " + value, lines::add);

    private static Map<String, Object> request(Object id, String method, Object params) {
        Map<String, Object> request = new HashMap<>();
        request.put("jsonrpc", "2.0");
        request.put("id", id);
        request.put("method", method);
        if (params != null) {
            request.put("params", params);
        }
        return request;
    }

    /** JSON-RPC 2.0, section 4: a request that is not JSON-RPC 2.0 is an invalid request, and no tool runs. */
    @Test
    void aRequestWhoseJsonrpcIsNot20IsAnInvalidRequestAndNoToolRuns() {
        AtomicInteger calls = new AtomicInteger();
        List<Tool> counting = List.of(new Tool("wait_for_event", arguments -> {
            calls.incrementAndGet();
            return Map.of("nothing_yet", true, "companion", "none");
        }), TOOLS.get(1));
        McpProtocol strict = new McpProtocol(counting, ToolEntries.served(FILE, counting), "0.0.1+test", value -> "JSON " + value,
                lines::add);
        Map<String, Object> wrong = request(11L, "tools/call", Map.of("name", "wait_for_event", "arguments", Map.of()));
        wrong.put("jsonrpc", "1.0");
        RpcReply reply = strict.handle(wrong);
        assertEquals(400, reply.status());
        assertEquals(Map.of("code", -32600, "message", "Invalid Request"), reply.body().get("error"));
        wrong.remove("jsonrpc");
        assertEquals(Map.of("code", -32600, "message", "Invalid Request"), strict.handle(wrong).body().get("error"));
        assertEquals(0, calls.get(), "a tool ran for a request that is not JSON-RPC 2.0");
    }

    /**
     * MCP 2025-11-25, base protocol: a request's id is a string or an integer, and not null. Any other id is an invalid
     * request, answered with no id as JSON-RPC 2.0, section 5, asks when the id cannot be read; no tool runs.
     */
    @Test
    void aRequestWhoseIdIsNotTextOrAWholeNumberIsAnInvalidRequestAndNoToolRuns() {
        AtomicInteger calls = new AtomicInteger();
        List<Tool> counting = List.of(new Tool("wait_for_event", arguments -> {
            calls.incrementAndGet();
            return Map.of("nothing_yet", true, "companion", "none");
        }), TOOLS.get(1));
        McpProtocol strict = new McpProtocol(counting, ToolEntries.served(FILE, counting), "0.0.1+test", value -> "JSON " + value,
                lines::add);
        List<Object> wrongIds = new ArrayList<>(Arrays.asList(null, Map.of("a", 1L), List.of(1L), true, 1.5));
        for (Object id : wrongIds) {
            RpcReply reply = strict.handle(request(id, "tools/call", Map.of("name", "wait_for_event", "arguments", Map.of())));
            assertEquals(400, reply.status(), "id " + id);
            assertEquals(Map.of("code", -32600, "message", "Invalid Request"), reply.body().get("error"), "id " + id);
            assertNull(reply.body().get("id"), "id " + id);
        }
        assertEquals(0, calls.get(), "a tool ran for a request whose id is not text or a whole number");
    }

    @Test
    void textAndWholeNumberIdsAreAnsweredWithTheSameId() {
        for (Object id : List.of("abc", 7L, 7, new BigInteger("9223372036854775809"))) {
            Map<String, Object> body = protocol.handle(request(id, "ping", null)).body();
            assertEquals(id, body.get("id"));
            assertEquals(Map.of(), body.get("result"));
        }
    }

    @Test
    void aNotificationWhoseJsonrpcIsNot20GetsNoAnswerAndRunsNothing() {
        RpcReply reply = protocol.handle(Map.of("jsonrpc", "1.0", "method", "notifications/initialized"));
        assertEquals(202, reply.status());
        assertNull(reply.body());
    }

    @Test
    void initializeAnswersOnRevision20251125WithTheServerNamedHallonia() {
        RpcReply reply = protocol.handle(request(1L, "initialize", Map.of("protocolVersion", "2026-07-28")));
        assertEquals(200, reply.status());
        assertEquals(Map.of("jsonrpc", "2.0", "id", 1L, "result", Map.of(
                "protocolVersion", "2025-11-25",
                "capabilities", Map.of("tools", Map.of("listChanged", false)),
                "serverInfo", Map.of("name", "hallonia", "version", "0.0.1+test"))), reply.body());
    }

    @Test
    void theInitializedNotificationIsAcceptedWith202AndNoBody() {
        Map<String, Object> notification = Map.of("jsonrpc", "2.0", "method", "notifications/initialized");
        RpcReply reply = protocol.handle(notification);
        assertEquals(202, reply.status());
        assertNull(reply.body());
    }

    @Test
    void pingAnswersAnEmptyResult() {
        assertEquals(Map.of("jsonrpc", "2.0", "id", "p", "result", Map.of()), protocol.handle(request("p", "ping", null)).body());
    }

    @Test
    void toolsListServesTheFilesEntriesForTheToolsThatExistInTheFilesOrder() {
        Map<String, Object> body = protocol.handle(request(2L, "tools/list", null)).body();
        assertEquals(Map.of("tools", List.of(FILE.get(0), FILE.get(2))), body.get("result"));
    }

    @Test
    void toolsCallAnswersTheToolsAnswerAsJsonTextNotAsAnError() {
        Map<String, Object> body = protocol.handle(request(3L, "tools/call", Map.of("name", "get_status", "arguments", Map.of()))).body();
        assertEquals(Map.of("content", List.of(Map.of("type", "text", "text", "JSON {refused=no_companion}")), "isError", false),
                body.get("result"));
    }

    /** A call that fails is answered with an internal error and logged once, the cause made safe and cut. */
    @Test
    void aToolThatFailsIsAnInternalErrorAndOneLogLine() {
        List<Tool> failing = List.of(new Tool("wait_for_event", arguments -> {
            throw new IllegalStateException("broken\nHALLONIA|ai-loop|forged " + "x".repeat(300));
        }), TOOLS.get(1));
        McpProtocol withAFailingTool =
                new McpProtocol(failing, ToolEntries.served(FILE, failing), "0.0.1+test", value -> "JSON " + value, lines::add);
        Map<String, Object> body = withAFailingTool.handle(
                request(9L, "tools/call", Map.of("name", "wait_for_event", "arguments", Map.of()))).body();
        assertEquals(Map.of("code", -32603, "message", "Internal error"), body.get("error"));
        String cause = ("java.lang.IllegalStateException: broken HALLONIA|ai-loop|forged " + "x".repeat(300)).substring(0, 200);
        assertEquals(List.of("HALLONIA|ai-loop|call failed|wait_for_event: " + cause), lines);
    }

    /**
     * The app's contact (issue 420, the owner's count "At the last contact"): every message the protocol is given is
     * told, before anything is read from it, whether it is answered, answered with an error, refused, or a notification
     * with no answer. One that fails is contact too: an error in one call is never a reason to count the app gone.
     */
    @Test
    void everyMessageIsContactWhateverBecomesOfIt() {
        AtomicInteger heard = new AtomicInteger();
        List<Tool> failing = List.of(new Tool("wait_for_event", arguments -> {
            throw new IllegalStateException("broken");
        }), TOOLS.get(1));
        McpProtocol counting = new McpProtocol(failing, ToolEntries.served(FILE, failing), "0.0.1+test",
                value -> "JSON " + value, lines::add, clientInfo -> { }, heard::incrementAndGet);
        List<Object> messages = new ArrayList<>(List.of(
                request(1L, "ping", null),
                request(2L, "tools/list", null),
                request(3L, "initialize", Map.of("clientInfo", Map.of("name", "app"))),
                request(4L, "tools/call", Map.of("name", "get_status", "arguments", Map.of())),
                request(5L, "tools/call", Map.of("name", "wait_for_event", "arguments", Map.of())),
                request(6L, "tools/call", Map.of("name", "no_such_tool")),
                request(7L, "server/discover", null),
                Map.of("jsonrpc", "2.0", "method", "notifications/initialized"),
                "not a message"));
        Map<String, Object> notTwoPointZero = request(8L, "ping", null);
        notTwoPointZero.put("jsonrpc", "1.0");
        messages.add(notTwoPointZero);
        for (int told = 1; told <= messages.size(); told++) {
            counting.handle(messages.get(told - 1));
            assertEquals(told, heard.get(), "after message " + told);
        }
    }

    @Test
    void aCallThatSucceedsLogsNothing() {
        protocol.handle(request(10L, "tools/call", Map.of("name", "get_status", "arguments", Map.of())));
        assertEquals(List.of(), lines);
    }

    @Test
    void toolsCallForAToolThatDoesNotExistIsAnInvalidParamsError() {
        Map<String, Object> body = protocol.handle(request(4L, "tools/call", Map.of("name", "give_order"))).body();
        assertEquals(Map.of("code", -32602, "message", "Unknown tool"), body.get("error"));
        assertEquals(4L, body.get("id"));
    }

    @Test
    void serverDiscoverIsMethodNotFound() {
        Map<String, Object> body = protocol.handle(request(5L, "server/discover", null)).body();
        assertEquals(Map.of("code", -32601, "message", "Method not found"), body.get("error"));
    }

    @Test
    void anyOtherMethodIsMethodNotFound() {
        Map<String, Object> body = protocol.handle(request(6L, "resources/list", null)).body();
        assertEquals(Map.of("code", -32601, "message", "Method not found"), body.get("error"));
    }

    @Test
    void aBatchIsAnInvalidRequestWith400() {
        RpcReply reply = protocol.handle(List.of(request(7L, "ping", null)));
        assertEquals(400, reply.status());
        assertEquals(Map.of("code", -32600, "message", "Invalid Request"), reply.body().get("error"));
    }

    @Test
    void aResponseFromTheClientIsAcceptedWith202() {
        assertEquals(202, protocol.handle(Map.of("jsonrpc", "2.0", "id", 8L, "result", Map.of())).status());
    }

    /**
     * RpcReply.java:8 (ACCEPTED): "a notification or a response the server accepts is answered 202 with no body"; the
     * Javadoc on RpcReply:5 says a null body is no body. A response is an error as well as a result (JSON-RPC 2.0,
     * section 5); a check that knows only results, or one that sends a body, fails here.
     */
    @Test
    void aResponseThatIsAnErrorIsAcceptedWith202AndNoBody() {
        RpcReply error = protocol.handle(Map.of("jsonrpc", "2.0", "id", 8L,
                "error", Map.of("code", -32601, "message", "Method not found")));
        assertEquals(202, error.status());
        assertNull(error.body());
    }

    /** RpcReply.java:8, as above, for a response that carries a result: 202 and no body. */
    @Test
    void aResponseThatIsAResultIsAcceptedWith202AndNoBody() {
        RpcReply result = protocol.handle(Map.of("jsonrpc", "2.0", "id", 8L, "result", Map.of()));
        assertEquals(202, result.status());
        assertNull(result.body());
    }

    @Test
    void aBodyThatIsNotJsonIsAParseErrorWith400() {
        RpcReply reply = McpProtocol.parseError();
        assertEquals(400, reply.status());
        assertEquals(Map.of("code", -32700, "message", "Parse error"), reply.body().get("error"));
    }

    @Test
    void aToolListThatLeavesOutAToolThatExistsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ToolEntries.served(List.of(FILE.get(0)), TOOLS));
    }

    @Test
    void aToolListEntryNotInTheFilesFormIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ToolEntries.served(List.of(Map.of("name", "wait_for_event")), TOOLS));
    }

    /**
     * ToolEntries.java:9-11: the file's entries each have a name, a description and an inputSchema, and a file that
     * "holds an entry not in that form" is refused. Both tools that exist have an entry; one entry lacks only its
     * description. The same list with the whole entry is served unchanged. It catches the description no longer
     * being required.
     */
    @Test
    void anEntryThatLacksOnlyItsDescriptionIsRefused() {
        Map<String, Object> noDescription = Map.of("name", "wait_for_event", "inputSchema", SCHEMA);
        List<Map<String, Object>> whole = List.of(FILE.get(0), FILE.get(2));
        assertEquals(whole, ToolEntries.served(whole, TOOLS));
        assertThrows(IllegalArgumentException.class,
                () -> ToolEntries.served(List.of(noDescription, FILE.get(2)), TOOLS));
    }

    /**
     * ToolEntries.java:10-11: "A file that leaves out a tool that exists, or holds an entry not in that form, is a
     * build defect and refused here." Every tool is in the file and valid; only an entry for no tool is malformed, so
     * a check that filters to the existing tools before it validates would let this pass.
     */
    @Test
    void aMalformedFileEntryForNoToolThatExistsIsStillRefused() {
        List<Object> entries = new ArrayList<>(FILE);
        entries.add(Map.of("name", "unused", "description", "unused"));
        assertThrows(IllegalArgumentException.class, () -> ToolEntries.served(entries, TOOLS));
    }

    /**
     * ToolEntries.java:10: the served entries are those "of the tools that exist, unchanged and in the file's order".
     * The file lists get_status before wait_for_event, the reverse of TOOLS' order; a result in the order of the tools
     * would fail.
     */
    @Test
    void servedEntriesAreTheFilesOwnAndInTheFilesOrderNotTheToolsOrder() {
        assertEquals(List.of(FILE.get(2), FILE.get(0)), ToolEntries.served(List.of(FILE.get(2), FILE.get(0)), TOOLS));
    }

    /** MCP 2025-11-25, tools: a call's {@code arguments} object reaches the tool as it was sent; anything else is none. */
    @Test
    void aToolCallsArgumentsReachTheTool() {
        List<Map<String, Object>> seen = new ArrayList<>();
        List<Tool> recording = List.of(new Tool("give_order", arguments -> {
            seen.add(arguments);
            return Map.of("outcome", "done");
        }));
        McpProtocol withOrders = new McpProtocol(recording, ToolEntries.served(FILE, recording), "0.0.1+test",
                value -> "JSON " + value, lines::add);
        Map<String, Object> sent = Map.of("event_id", "1-1", "word", "gather", "kind", "wood", "count", 12L);
        withOrders.handle(request(5L, "tools/call", Map.of("name", "give_order", "arguments", sent)));
        withOrders.handle(request(6L, "tools/call", Map.of("name", "give_order", "arguments", "not an object")));
        withOrders.handle(request(7L, "tools/call", Map.of("name", "give_order")));
        assertEquals(List.of(sent, Map.of(), Map.of()), seen);
    }

    /**
     * Loop contract line 286: "A request body over 64 KiB is refused with 413" (HttpRules.java:70, "Over 64 KiB is
     * refused"), so 65,536 bytes is read, 65,537 is refused, and the endpoint states 65,536 as its longest body.
     * Catches the endpoint stating or applying a limit other than the written one, or one that disagrees with itself.
     */
    @Test
    void theEndpointReadsABodyOf64KiBAndRefusesOneByteMore() {
        McpEndpoint endpoint = new McpEndpoint(25580, protocol);
        assertFalse(endpoint.bodyTooLarge(65_536));
        assertTrue(endpoint.bodyTooLarge(65_537));
        assertEquals(65_536L, endpoint.longestBody());
    }

    /**
     * McpProtocol.java:46-47: the callback is told "the {@code clientInfo} of each {@code initialize}, as the app sent
     * it". Two initializes with different clientInfo give two calls, each with the map as sent.
     */
    @Test
    void everyInitializeTellsTheCallbackItsClientInfoAsSent() {
        List<Object> connected = new ArrayList<>();
        McpProtocol told = new McpProtocol(TOOLS, ToolEntries.served(FILE, TOOLS), "0.0.1+test",
                value -> "JSON " + value, lines::add, connected::add);
        Map<String, Object> first = Map.of("name", "toy-app", "version", "1.0", "toyField", "extra");
        Map<String, Object> second = Map.of("name", "other-app", "version", "2.0");

        told.handle(request(1L, "initialize", Map.of("protocolVersion", "2025-11-25", "clientInfo", first)));
        assertEquals(List.of(first), connected);
        told.handle(request(2L, "initialize", Map.of("protocolVersion", "2025-11-25", "clientInfo", second)));
        assertEquals(List.of(first, second), connected);
    }
}
