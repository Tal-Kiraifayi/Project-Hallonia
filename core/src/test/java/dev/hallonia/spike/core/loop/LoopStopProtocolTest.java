package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * A call of the {@code stop} tool is contact for the count of leaving but asks for no return (the persistence design,
 * section 6; contract, section 4). Driven through the protocol's {@code handle} with the real messages, as the endpoint
 * does: the decision is made once, before the tool runs, so the stop tool's own contact cannot make a request.
 */
class LoopStopProtocolTest {
    private static final String KEY = "owner-a";
    private static final String OTHER = "owner-b";

    private final FakeGame game = new FakeGame();
    private final AtomicLong monotonic = new AtomicLong();
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(1), Duration.ofMillis(100), Duration.ofMinutes(5),
            Duration.ofSeconds(120), Duration.ofSeconds(200), System::nanoTime, monotonic::get);
    private final McpProtocol protocol = new McpProtocol(Tool.of(loop), List.of(), "test", value -> "", line -> { },
            loop::clientConnected, loop::heardFrom, loop::heardAStop);
    private long ids;

    private void call(String tool) {
        protocol.handle(Map.of("jsonrpc", "2.0", "id", ++ids, "method", "tools/call",
                "params", Map.of("name", tool, "arguments", Map.of())));
    }

    private void companionPutAway(String key, long number) {
        game.candidates.add(key);
        loop.companionMade(key, DecisionLines.Made.JOINED);
        loop.companionPutAway(key, number);
    }

    @Test
    void aStopCallWhilePutAwayAsksForNoReturn() {
        companionPutAway(KEY, 4);
        call("stop");
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack);
    }

    @Test
    void aWaitCallAfterAStopAsksForTheReturn() {
        companionPutAway(KEY, 4);
        call("stop");
        call("wait_for_event");
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#4"), game.broughtBack);
    }

    /** A request an earlier wait call made is not taken away by a stop before the server's second. */
    @Test
    void aWaitCallThenAStopBeforeTheSecondKeepsTheRequest() {
        companionPutAway(KEY, 4);
        call("wait_for_event");
        call("stop");
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#4"), game.broughtBack);
    }

    @Test
    void aStopWithSeveralPutAwayAsksForNothing() {
        companionPutAway(KEY, 1);
        companionPutAway(OTHER, 2);
        call("stop");
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack);
    }
}
