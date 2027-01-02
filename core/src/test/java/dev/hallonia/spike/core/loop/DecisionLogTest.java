package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Triage;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Story S0.2.5 of the Epic 0 design, the decision log, in the core on a fake game: every line kind of the loop
 * contract's section 5 with its fields, their order and its tier (criterion 1); when each is made; an event dropped as
 * it arrives logged as made first (criterion 8); the rows that write a {@code table_row} line (criterion 9); the only
 * text a player wrote, and no field for a secret (criterion 4). Expected values come from the contract and the design,
 * never from a run.
 */
class DecisionLogTest {
    private static final Duration WAIT = Duration.ofMillis(50);
    private static final Duration HAND_OFF = Duration.ofMillis(20);
    private static final String KEY = "owner-a";
    private static final String OTHER = "owner-b";
    private static final String T0 = "2026-12-06T10:15:30.120Z";
    private static final Map<String, Object> CLIENT = client("claude-code", "2.1.335");

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, WAIT, HAND_OFF);
    private final ExecutorService calls = Executors.newCachedThreadPool();

    @AfterEach
    void stopCalls() {
        calls.shutdownNow();
    }

    private static Map<String, Object> client(String name, String version) {
        Map<String, Object> client = new LinkedHashMap<>();
        client.put("name", name);
        client.put("version", version);
        return client;
    }

    private String companionHere() {
        game.candidates.add(KEY);
        return loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    private void request(String words) {
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner(words)));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> delivered() {
        return (Map<String, Object>) loop.waitForEvent().get("event");
    }

    private Map<String, Object> order(Object eventId, Object word, Object... arguments) {
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("event_id", eventId);
        inputs.put("word", word);
        for (int i = 0; i < arguments.length; i += 2) {
            inputs.put((String) arguments[i], arguments[i + 1]);
        }
        return loop.giveOrder(inputs);
    }

    private List<Map<String, Object>> lines() {
        return game.logged.stream().map(LogLine::toMap).toList();
    }

    private List<Map<String, Object>> linesOf(String kind) {
        return lines().stream().filter(line -> kind.equals(line.get("line"))).toList();
    }

    private Map<String, Object> onlyLineOf(String kind) {
        List<Map<String, Object>> found = linesOf(kind);
        assertEquals(1, found.size(), kind + " lines: " + found);
        return found.getFirst();
    }

    private List<String> kinds() {
        return lines().stream().map(line -> (String) line.get("line")).toList();
    }

    /** The line's keys in order, which must be the contract's: t, line, companion, tier, then the kind's own. */
    private static void assertKeys(Map<String, Object> line, String... kindsOwn) {
        List<String> expected = new ArrayList<>(List.of("t", "line", "companion", "tier"));
        expected.addAll(Arrays.asList(kindsOwn));
        assertEquals(expected, new ArrayList<>(line.keySet()), "fields of " + line);
    }

    private void moveClock(Duration by) {
        game.now = game.now.plus(by);
    }

    // ---- every line kind: its fields, their order, its tier (criterion 1) ----

    @Test
    void companionMadeAndEndedName_theirWhy_atTier0() {
        companionHere();
        game.logged.clear();
        loop.companionEnded(KEY, DecisionLines.Ended.FRESH);
        loop.companionMade(KEY, DecisionLines.Made.FRESH);
        loop.companionEnded(KEY, DecisionLines.Ended.REPLACED);
        loop.companionMade(KEY, DecisionLines.Made.REPLACED);
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.companionEnded(KEY, DecisionLines.Ended.SERVER_STOP);
        List<Map<String, Object>> found = lines();
        assertEquals(List.of("fresh", "fresh", "replaced", "replaced", "left", "joined", "server_stop"),
                found.stream().map(line -> line.get("why")).toList());
        List<String> expected =
                List.of("companion_ended", "companion_made", "companion_ended", "companion_made", "companion_ended",
                        "companion_made", "companion_ended");
        assertEquals(expected, kinds());
        for (Map<String, Object> line : found) {
            assertKeys(line, "why");
            assertEquals(T0, line.get("t"));
            assertEquals(KEY, line.get("companion"));
            assertEquals(0, line.get("tier"));
        }
    }

    @Test
    void anEndForACompanionTheLoopDoesNotKnowWritesNoLine() {
        loop.companionEnded("nobody", DecisionLines.Ended.LEFT);
        assertEquals(List.of(), lines());
    }

    @Test
    void clientConnectedNamesTheAppsNameAndVersionAsSent_atTier0() {
        companionHere();
        Map<String, Object> sent = new LinkedHashMap<>(CLIENT);
        sent.put("title", "not the contract's");
        loop.clientConnected(sent);
        Map<String, Object> line = onlyLineOf("client_connected");
        assertKeys(line, "client");
        assertEquals(CLIENT, line.get("client"));
        assertEquals(0, line.get("tier"));
        assertEquals(KEY, line.get("companion"));
    }

    @Test
    void clientConnectedWithNoClientInfoHasNullNameAndVersion() {
        loop.clientConnected(null);
        Map<String, Object> line = onlyLineOf("client_connected");
        assertEquals(client(null, null), line.get("client"));
        assertEquals(null, line.get("companion"), "no candidate");
    }

    @Test
    void theProtocolTellsTheLoopOfEachInitialize() {
        McpProtocol protocol = new McpProtocol(Tool.of(loop), List.of(), "test", value -> "", line -> { },
                loop::clientConnected);
        protocol.handle(Map.of("jsonrpc", "2.0", "id", 1L, "method", "initialize",
                "params", Map.of("clientInfo", CLIENT, "protocolVersion", "2025-11-25")));
        assertEquals(CLIENT, onlyLineOf("client_connected").get("client"));
    }

    @Test
    void attachedOnTheFirstWaitCallOnly_withTheLastClient_atTierAi() {
        companionHere();
        loop.clientConnected(client("first", "1"));
        loop.clientConnected(CLIENT);
        loop.waitForEvent();
        loop.waitForEvent();
        Map<String, Object> line = onlyLineOf("attached");
        assertKeys(line, "client");
        assertEquals(CLIENT, line.get("client"));
        assertEquals("ai", line.get("tier"));
        assertEquals(KEY, line.get("companion"));
    }

    @Test
    void attachedWithNoAppConnectedHasNoClient() {
        companionHere();
        loop.waitForEvent();
        assertEquals(null, onlyLineOf("attached").get("client"));
    }

    @Test
    void goneByStopNamesItsWhyAndTheCompanionDriven_thenEachEventDropped() {
        String id = companionHere();
        loop.waitForEvent();
        request("one");
        loop.raise(KEY, new EventDetail.Timer());
        game.logged.clear();
        loop.stop();
        assertEquals(List.of("gone", "event_dropped", "event_dropped"), kinds());
        Map<String, Object> gone = onlyLineOf("gone");
        assertKeys(gone, "why");
        assertEquals("stop", gone.get("why"));
        assertEquals("ai", gone.get("tier"));
        assertEquals(KEY, gone.get("companion"));
        assertEquals(List.of(id + "-1", id + "-2"),
                linesOf("event_dropped").stream().map(line -> line.get("event_id")).toList());
        linesOf("event_dropped").forEach(line -> assertEquals("ai_gone", line.get("why")));
    }

    /**
     * The time passed in decides whether the AI has gone; the lines are timed by the clock read under the lock, so a
     * line another thread wrote while the main thread waited for the lock never has a later time than the gone line.
     */
    @Test
    void goneByTheClockIsNoCall_timedByTheClockReadUnderTheLock() {
        companionHere();
        loop.waitForEvent();
        request("dropped as the AI goes");
        game.logged.clear();
        Instant asked = game.now.plus(Duration.ofSeconds(120));
        game.now = asked.plusMillis(7);
        loop.askWhetherGone(asked);
        assertEquals(List.of("gone", "event_dropped"), kinds());
        Map<String, Object> gone = onlyLineOf("gone");
        assertEquals("no_call", gone.get("why"));
        assertEquals("2026-12-06T10:17:30.127Z", gone.get("t"));
        assertEquals("2026-12-06T10:17:30.127Z", onlyLineOf("event_dropped").get("t"));
    }

    @Test
    void aGoneThatDroveNoCompanionNamesNone() {
        loop.waitForEvent();
        loop.stop();
        assertEquals(null, onlyLineOf("gone").get("companion"));
    }

    @Test
    void aWaitCallReplacedWritesWaitReplaced_atTier0() throws Exception {
        Loop longWait = new Loop(game, 16, Duration.ofSeconds(30), HAND_OFF);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        Future<Map<String, Object>> first = calls.submit(longWait::waitForEvent);
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!longWait.hasOpenWait() && System.nanoTime() < giveUp) {
            Thread.sleep(1);
        }
        Future<Map<String, Object>> second = calls.submit(longWait::waitForEvent);
        assertEquals(Map.of("replaced", true), first.get(5, TimeUnit.SECONDS));
        longWait.raise(KEY, new EventDetail.Timer());
        second.get(5, TimeUnit.SECONDS);
        Map<String, Object> line = onlyLineOf("wait_replaced");
        assertKeys(line);
        assertEquals(0, line.get("tier"));
        assertEquals(KEY, line.get("companion"));
    }

    @Test
    void eventMadeForARequestCarriesTheWholeSnapshotAndTheWords_atTierOwner() {
        String id = companionHere();
        loop.waitForEvent();
        game.logged.clear();
        request("stay here");
        Map<String, Object> line = onlyLineOf("event_made");
        assertKeys(line, "event_id", "kind", "version", "snapshot", "words");
        assertEquals(id + "-1", line.get("event_id"));
        assertEquals("request", line.get("kind"));
        assertEquals(0L, line.get("version"));
        assertEquals(FakeGame.snapshotNumbered(1).toMap(), line.get("snapshot"));
        assertEquals(Map.of("text", "stay here", "from", "owner", "cut", false), line.get("words"));
        assertEquals("owner", line.get("tier"));
    }

    @Test
    void eventMadeForWhatTheTableEscalatedIsTier1_withItsKindsFields() {
        companionHere();
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.COUNT_REACHED,
                "they have the logs", "They picked up 8 logs."));
        loop.raise(KEY, new EventDetail.Timer());
        loop.raise(KEY, new EventDetail.NoRowMatches("owner_far"));
        List<Map<String, Object>> made = linesOf("event_made");
        assertKeys(made.get(0), "event_id", "kind", "version", "snapshot", "errand", "reason_code", "reason", "tally");
        assertEquals(List.of("gather wood", "count_reached", "they have the logs", "They picked up 8 logs."),
                List.of(made.get(0).get("errand"), made.get(0).get("reason_code"), made.get(0).get("reason"),
                        made.get(0).get("tally")));
        assertKeys(made.get(1), "event_id", "kind", "version", "snapshot");
        assertKeys(made.get(2), "event_id", "kind", "version", "snapshot", "what");
        assertEquals("owner_far", made.get(2).get("what"));
        made.forEach(line -> assertEquals(1, line.get("tier")));
        assertEquals(List.of("goal_finished", "timer", "no_row_matches"),
                made.stream().map(line -> line.get("kind")).toList());
    }

    @Test
    void aTimerMergedIntoOneQueuedIsNotMade() {
        companionHere();
        loop.raise(KEY, new EventDetail.Timer());
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(1, linesOf("event_made").size());
        assertEquals(List.of(), linesOf("event_dropped"));
    }

    @Test
    void eventSentCarriesTheVersionAndSnapshotAsDelivered_atTierAi() {
        companionHere();
        request("come");
        game.logged.clear();
        Map<String, Object> event = delivered();
        Map<String, Object> line = onlyLineOf("event_sent");
        assertKeys(line, "event_id", "version", "snapshot");
        assertEquals(event.get("event_id"), line.get("event_id"));
        assertEquals(event.get("version"), line.get("version"));
        assertEquals(event.get("snapshot"), line.get("snapshot"));
        assertEquals("ai", line.get("tier"));
    }

    @Test
    void anEventSentWithAFreshSnapshotSaysRefreshed() {
        companionHere();
        request("come");
        loop.aiOrderRaisedVersion(KEY);
        game.logged.clear();
        Map<String, Object> event = delivered();
        Map<String, Object> line = onlyLineOf("event_sent");
        assertKeys(line, "event_id", "version", "snapshot", "refreshed");
        assertEquals(true, line.get("refreshed"));
        assertEquals(1L, line.get("version"));
        assertEquals(event.get("snapshot"), line.get("snapshot"));
        assertTrue(!line.get("snapshot").equals(FakeGame.snapshotNumbered(1).toMap()),
                "the fresh snapshot, not the one it was made with");
    }

    @Test
    void orderReceivedHasTheContractsFieldsInOrder_atTierAi() {
        String id = companionHere();
        request("gather");
        String eventId = (String) delivered().get("event_id");
        game.logged.clear();
        order(eventId, "Gather", "kind", "WOOD", "count", 12L, "model", "claude-haiku-5-5");
        Map<String, Object> line = onlyLineOf("order_received");
        assertKeys(line, "event_id", "word", "kind", "count", "outcome", "effects", "version", "model");
        assertEquals(id + "-1", line.get("event_id"));
        assertEquals("Gather", line.get("word"), "as the AI gave it");
        assertEquals("WOOD", line.get("kind"));
        assertEquals(12L, line.get("count"));
        assertEquals("started", line.get("outcome"));
        assertEquals(List.of(), line.get("effects"));
        assertEquals(1L, line.get("version"), "after the order");
        assertEquals("claude-haiku-5-5", line.get("model"));
        assertEquals("ai", line.get("tier"));
    }

    @Test
    void anOrderWithNoModelIsUnknown_andALongOneIsCutAt64() {
        companionHere();
        request("one");
        order(delivered().get("event_id"), "hold");
        request("two");
        order(delivered().get("event_id"), "hold", "model", "m".repeat(80));
        assertEquals(List.of("unknown", "m".repeat(64)),
                linesOf("order_received").stream().map(line -> line.get("model")).toList());
    }

    @Test
    void everyRefusalIsAnOrderReceived_withNoVersionWhenNoCompanionWasSelected() {
        order("1-1", "hold");
        companionHere();
        order("1-9", "hold");
        request("one");
        Object eventId = delivered().get("event_id");
        order(eventId, "come");
        order(eventId, "hold");
        List<Map<String, Object>> received = linesOf("order_received");
        assertEquals(List.of("refused_no_companion", "refused_unknown_event", "refused_unknown_word",
                "refused_second_order"),
                received.stream().map(line -> line.get("outcome")).toList());
        assertEquals(null, received.get(0).get("version"));
        assertEquals(null, received.get(0).get("companion"));
        assertEquals(0L, received.get(1).get("version"));
        assertEquals("come", received.get(2).get("word"));
        assertEquals(null, received.get(2).get("kind"));
        assertEquals(null, received.get(2).get("count"));
    }

    @Test
    void anOrderFromTheAiThatDropsQueuedEventsIsReceivedThenEachDropped() {
        companionHere();
        request("one");
        Object eventId = delivered().get("event_id");
        loop.raise(KEY, new EventDetail.Timer());
        game.logged.clear();
        order(eventId, "hold");
        assertEquals(List.of("order_received", "event_dropped"), kinds());
        assertEquals("ai_order", onlyLineOf("event_dropped").get("why"));
    }

    @Test
    void serverBusyNamesTheToolAndWhatEachToolGives_atTier0() {
        companionHere();
        request("busy");
        Object eventId = delivered().get("event_id");
        game.logged.clear();
        game.mainThreadBusy = true;
        order(eventId, "hold");
        loop.getStatus();
        game.mainThreadBusy = false;
        request("refresh me");
        loop.aiOrderRaisedVersion(KEY);
        game.mainThreadBusy = true;
        assertEquals(Map.of("refused", "server_busy"), loop.waitForEvent());
        List<Map<String, Object>> busy = linesOf("server_busy");
        assertEquals(3, busy.size(), busy.toString());
        assertKeys(busy.get(0), "tool", "event_id", "word");
        assertEquals(List.of("give_order", eventId, "hold"),
                List.of(busy.get(0).get("tool"), busy.get(0).get("event_id"), busy.get(0).get("word")));
        assertKeys(busy.get(1), "tool");
        assertEquals("get_status", busy.get(1).get("tool"));
        assertKeys(busy.get(2), "tool", "event_id");
        assertEquals("wait_for_event", busy.get(2).get("tool"));
        assertEquals(loop.queued(KEY).getFirst().id(), busy.get(2).get("event_id"));
        busy.forEach(line -> assertEquals(0, line.get("tier")));
        assertEquals(List.of(), linesOf("order_received"), "a busy answer is not an order received");
    }

    /**
     * A wait call whose one hand-off of a fresh snapshot gets no answer, with what happens meanwhile, while the loop's
     * lock is let go. The call is then interrupted, as the listener stopping does, and an interrupted call answers as
     * when its timer runs out: so the busy path at delivery is reached with no thread of the test's and no clock.
     */
    private Map<String, Object> waitWhoseHandOffIsNotAnswered(Runnable meanwhile) {
        game.mainThreadBusy = true;
        game.whileTheNextHandOffWaits.set(() -> {
            meanwhile.run();
            Thread.currentThread().interrupt();
        });
        try {
            return loop.waitForEvent();
        } finally {
            Thread.interrupted();
        }
    }

    /**
     * A stop that drops the event while its hand-off is not answered leaves no busy answer for it: the call looks at
     * the queue again (contract, section 6) and finds it empty. No server_busy line follows the event's event_dropped
     * line (HAL-DEF-8).
     */
    @Test
    void anEventAStopDropsDuringItsHandOffHasNoServerBusyLine_theQueueIsLookedAtAgain() {
        companionHere();
        request("dropped while it is refreshed");
        loop.aiOrderRaisedVersion(KEY);
        Object eventId = loop.queued(KEY).getFirst().id();
        Map<String, Object> answer = waitWhoseHandOffIsNotAnswered(loop::stop);
        assertEquals(List.of(eventId), linesOf("event_dropped").stream().map(line -> line.get("event_id")).toList());
        assertEquals(List.of(), linesOf("server_busy"), "lines: " + kinds());
        assertEquals(Map.of("nothing_yet", true, "companion", "here"), answer);
    }

    /** The same event still first in the queue: the busy answer and its line, the event staying first (section 6). */
    @Test
    void anEventStillFirstAfterItsHandOffIsNotAnsweredHasTheBusyAnswerAndItsLine() {
        companionHere();
        request("still first");
        loop.aiOrderRaisedVersion(KEY);
        Object eventId = loop.queued(KEY).getFirst().id();
        Map<String, Object> answer = waitWhoseHandOffIsNotAnswered(() -> { });
        assertEquals(Map.of("refused", "server_busy"), answer);
        assertEquals(1, game.handOffs.get(), "the busy answer did not come from the one hand-off");
        Map<String, Object> busy = onlyLineOf("server_busy");
        assertEquals(List.of("wait_for_event", eventId), List.of(busy.get("tool"), busy.get("event_id")));
        assertEquals(eventId, loop.queued(KEY).getFirst().id(), "the event did not stay first in the queue");
    }

    @Test
    void orderTypedHasTheWordItsArgumentsTheOutcomeAndTheVersionAfter_atTierOwner() {
        companionHere();
        request("waits");
        loop.raise(KEY, new EventDetail.Timer());
        game.logged.clear();
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("kind", "wood");
        arguments.put("count", 8);
        loop.typedOrderRaisedVersion(KEY, new TypedOrder("gather", arguments, Outcome.STARTED));
        assertEquals(List.of("order_typed", "event_dropped", "event_dropped"), kinds());
        Map<String, Object> line = onlyLineOf("order_typed");
        assertKeys(line, "word", "kind", "count", "outcome", "version");
        assertEquals(List.of("gather", "wood", 8, "started", 1L),
                List.of(line.get("word"), line.get("kind"), line.get("count"), line.get("outcome"),
                        line.get("version")));
        assertEquals("owner", line.get("tier"));
        linesOf("event_dropped").forEach(dropped -> assertEquals("typed_order", dropped.get("why")));
    }

    /** As the game does it: the triage table weighs a follow or hold, then its order is noted. */
    private void typed(String key, String word) {
        loop.triaged(key, Triage.Decision.OBEY_NOW);
        loop.typedOrderRaisedVersion(key, TypedOrder.of(word, Outcome.DONE));
    }

    private void typed(String word) {
        typed(KEY, word);
    }

    private void followAndHold(String key, int orders) {
        for (int order = 1; order <= orders; order++) {
            typed(key, order % 2 == 0 ? "hold" : "follow");
        }
    }

    private void followAndHold(int orders) {
        followAndHold(KEY, orders);
    }

    /** LIM-36: a log that keeps every file must not grow by a player typing follow and hold without end. */
    @Test
    void ofFollowAndHoldTypedQuicklyTenAMinuteAreWritten_andTheRestCountedInOneLine() {
        companionHere();
        game.logged.clear();
        followAndHold(1000);
        assertEquals(10, linesOf("order_typed").size());
        assertEquals(10, linesOf("table_row").size());
        moveClock(Duration.ofMinutes(1));
        typed("follow");
        List<Map<String, Object>> orders = linesOf("order_typed");
        assertEquals(12, orders.size());
        Map<String, Object> counted = orders.get(10);
        assertKeys(counted, "word", "outcome", "version", "times");
        assertEquals(List.of(T0, "hold", 1000L, 990),
                List.of(counted.get("t"), counted.get("word"), counted.get("version"), counted.get("times")));
        assertKeys(orders.get(11), "word", "outcome", "version");
        assertEquals(1001L, orders.get(11).get("version"));
        assertEquals(11, linesOf("table_row").size());
    }

    /** What is worth keeping is always written, each in its place, after the order it came after. */
    @Test
    void jobsDeathsAndReturnsAreAlwaysWritten_theOrderBeforeThemToo() {
        companionHere();
        followAndHold(12);
        game.logged.clear();
        for (int job = 0; job < 20; job++) {
            loop.triaged(KEY, Triage.Decision.START_NOW);
            loop.typedOrderRaisedVersion(KEY, new TypedOrder("gather", Map.of("kind", "wood"), Outcome.STARTED));
        }
        assertEquals(20, linesOf("table_row").size());
        assertEquals(List.of("hold", "gather"),
                linesOf("order_typed").stream().map(line -> line.get("word")).distinct().toList());
        assertEquals(21, linesOf("order_typed").size());
        game.logged.clear();
        typed("follow");
        loop.happened(KEY, LifeEvent.died(HERE, "minecraft:fall", null, null));
        loop.happened(KEY, LifeEvent.returned(HERE));
        assertEquals(List.of("order_typed", "companion_died", "companion_returned"), kinds());
        assertKeys(lines().getFirst(), "word", "outcome", "version");
    }

    /** Nothing that was counted is lost with the companion: not at its end, nor if another takes its place. */
    @Test
    void whatWasCountedIsWrittenBeforeTheCompanionsEnd() {
        companionHere();
        followAndHold(13);
        game.logged.clear();
        loop.companionMade(KEY, DecisionLines.Made.FRESH);
        assertEquals(List.of("order_typed", "companion_made"), kinds());
        assertEquals(3, lines().getFirst().get("times"));
        followAndHold(12);
        game.logged.clear();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(List.of("order_typed", "companion_ended"), kinds());
        assertEquals(2, lines().getFirst().get("times"));
    }

    /** A new minute in which both have used up their lines, then one more hold each, a second apart, in this order. */
    private void oneHeldBackOfEach(String first, String second) {
        moveClock(Duration.ofMinutes(1));
        followAndHold(first, 10);
        followAndHold(second, 10);
        game.logged.clear();
        for (String key : List.of(first, second)) {
            moveClock(Duration.ofSeconds(1));
            typed(key, "hold");
        }
        assertEquals(List.of(), kinds());
        moveClock(Duration.ofSeconds(1));
    }

    private void assertInTheOrderOfTheirTimes(String... companions) {
        List<Map<String, Object>> found = lines();
        assertEquals(List.of(companions), found.stream().map(line -> line.get("companion")).toList());
        List<String> times = found.stream().map(line -> (String) line.get("t")).toList();
        assertEquals(times.stream().sorted().toList(), times);
    }

    /** The log's times don't go back (spikes/decision_log_measures.py stops at one that does), however many are here. */
    @Test
    void whatWasCountedIsWrittenBeforeTheNextLineOfAnybody_theOldestFirst() {
        companionHere();
        loop.companionMade(OTHER, DecisionLines.Made.JOINED);

        oneHeldBackOfEach(KEY, OTHER);
        loop.happened("nobody", LifeEvent.error(KnownError.UNKNOWN));
        assertEquals(List.of("order_typed", "order_typed", "error"), kinds());
        assertInTheOrderOfTheirTimes(KEY, OTHER, "nobody");

        oneHeldBackOfEach(OTHER, KEY);
        loop.companionMade(KEY, DecisionLines.Made.FRESH);
        assertEquals(List.of("order_typed", "order_typed", "companion_made"), kinds());
        assertInTheOrderOfTheirTimes(OTHER, KEY, KEY);

        oneHeldBackOfEach(OTHER, KEY);
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(List.of("order_typed", "order_typed", "companion_ended"), kinds());
        assertInTheOrderOfTheirTimes(OTHER, KEY, KEY);
    }

    /** The limit is for what a player types: an order of the AI's has its lines, and the owner's are counted still. */
    @Test
    void anAisFollowHasItsTableRow_alsoWhileItsOwnersOrdersAreOnlyCounted() {
        companionHere();
        followAndHold(12);
        request("follow me");
        Object eventId = delivered().get("event_id");
        game.entryPoint = word -> {
            loop.triaged(KEY, Triage.Decision.OBEY_NOW);
            return FakeGame.passing(word);
        };
        game.logged.clear();
        order(eventId, "follow");
        assertEquals(List.of("table_row", "order_received"), kinds());
        typed("hold");
        assertEquals(List.of("table_row", "order_received"), kinds());
    }

    private void refused(int orders) {
        for (int order = 1; order <= orders; order++) {
            loop.triagedAndRefused(KEY, Triage.Decision.START_NOW_SHELVING_JOB);
        }
    }

    /** LIM-36: clicks on the request screen are no commands, so the game doesn't bound how many are refused. */
    @Test
    void ofRefusedOrdersTenAMinuteAreWritten_andTheRestCountedInOneLine() {
        companionHere();
        game.logged.clear();
        refused(1000);
        assertEquals(10, linesOf("table_row").size());
        linesOf("table_row").forEach(line -> assertKeys(line, "row", "decision"));
        moveClock(Duration.ofMinutes(1));
        refused(1);
        List<Map<String, Object>> rows = linesOf("table_row");
        assertEquals(12, rows.size());
        assertKeys(rows.get(10), "row", "decision", "times");
        assertEquals(List.of(T0, "1", "start_now_shelving_job", 990),
                List.of(rows.get(10).get("t"), rows.get(10).get("row"), rows.get(10).get("decision"),
                        rows.get(10).get("times")));
        assertKeys(rows.get(11), "row", "decision");
    }

    /** A click that led to work keeps its lines, and the count of those refused before it comes first. */
    @Test
    void aJobTakenOnAfterManyRefusedHasItsLines() {
        companionHere();
        refused(12);
        game.logged.clear();
        loop.triaged(KEY, Triage.Decision.START_NOW);
        loop.typedOrderRaisedVersion(KEY, new TypedOrder("craft", Map.of("item", "stick"), Outcome.STARTED));
        assertEquals(List.of("table_row", "table_row", "order_typed"), kinds());
        assertEquals(2, lines().getFirst().get("times"));
    }

    /** Each has its own count: clicks refused don't use up the lines of follow and hold, nor the other way round. */
    @Test
    void refusedOrdersAndFollowAndHoldAreCountedApart() {
        companionHere();
        refused(10);
        game.logged.clear();
        typed("follow");
        assertEquals(List.of("table_row", "order_typed"), kinds());
        followAndHold(20);
        refused(1);
        game.logged.clear();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(Set.of("table_row", "order_typed", "companion_ended"), Set.copyOf(kinds()));
        assertEquals(3, kinds().size());
        assertEquals("companion_ended", kinds().getLast());
    }

    /** The limit is for what a player gives: a refused order of the AI's has its line. */
    @Test
    void anAisRefusedOrderHasItsTableRow_alsoWhileItsOwnersAreOnlyCounted() {
        companionHere();
        refused(10);
        request("get some wood");
        Object eventId = delivered().get("event_id");
        game.entryPoint = word -> {
            loop.triagedAndRefused(KEY, Triage.Decision.START_NOW_SHELVING_JOB);
            return FakeGame.passing(word);
        };
        game.logged.clear();
        order(eventId, "follow");
        assertEquals(List.of("table_row", "order_received"), kinds());
    }

    /** A clock set back does not silence the log until it has caught up. */
    @Test
    void aClockSetBackBeginsANewMinute() {
        companionHere();
        followAndHold(10);
        game.logged.clear();
        moveClock(Duration.ofHours(-1));
        typed("hold");
        assertEquals(List.of("table_row", "order_typed"), kinds());
    }

    @Test
    void anEndedCompanionsQueuedEventsAreDroppedAfterItsEndLine() {
        companionHere();
        request("one");
        loop.raise(KEY, new EventDetail.NoRowMatches("owner_far"));
        game.logged.clear();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(List.of("companion_ended", "event_dropped", "event_dropped"), kinds());
        linesOf("event_dropped").forEach(line -> assertEquals("companion_ended", line.get("why")));
    }

    @Test
    void tableRowHasItsRowAndDecision_atTier1() {
        companionHere();
        game.logged.clear();
        loop.triaged(KEY, Triage.Decision.OBEY_NOW_SHELVING_JOB);
        Map<String, Object> line = onlyLineOf("table_row");
        assertKeys(line, "row", "decision");
        assertEquals("1", line.get("row"));
        assertEquals("obey_now_shelving_job", line.get("decision"));
        assertEquals(1, line.get("tier"));
    }

    private static final Snapshot.Place HERE = new Snapshot.Place("world", 120, 64, -310);

    private Map<String, Object> onlyLineAfter(LifeEvent event) {
        companionHere();
        game.logged.clear();
        loop.happened(KEY, event);
        Map<String, Object> line = onlyLineOf(event.kind().wire());
        assertEquals(KEY, line.get("companion"));
        assertEquals(0, line.get("tier"));
        return line;
    }

    /** The contract, section 5: a job's end as its {@code goal_finished} has it, whether or not an AI is attached. */
    @Test
    void jobEndedHasTheFieldsOfGoalFinished_atTier0() {
        Map<String, Object> line = onlyLineAfter(LifeEvent.jobEnded(new EventDetail.GoalFinished("gather wood",
                EventDetail.ReasonCode.PACK_FULL, "pack full", "5 of 8 logs")));
        assertKeys(line, "errand", "reason_code", "reason", "tally");
        assertEquals(List.of("gather wood", "pack_full", "pack full", "5 of 8 logs"),
                List.of(line.get("errand"), line.get("reason_code"), line.get("reason"), line.get("tally")));
    }

    /** The owner, 2027-01-01 (A7): "Their cause of death goes in book of life and a note of their current task". */
    @Test
    void companionDiedHasThePlaceTheCauseWhoDidItAndTheJob_atTier0() {
        Map<String, Object> line = onlyLineAfter(LifeEvent.died(HERE, "minecraft:explosion", "minecraft:creeper",
                new Snapshot.Job("gather iron", "mining iron", "3 of 8")));
        assertKeys(line, "at", "cause", "by", "job");
        assertEquals(Map.of("world", "world", "x", 120, "y", 64, "z", -310), line.get("at"));
        assertEquals("minecraft:explosion", line.get("cause"));
        assertEquals("minecraft:creeper", line.get("by"));
        assertEquals(Map.of("name", "gather iron", "doing", "mining iron", "progress", "3 of 8"), line.get("job"));
    }

    @Test
    void aDeathWithNothingKnownButItsPlaceSaysSoWithNulls() {
        Map<String, Object> line = onlyLineAfter(LifeEvent.died(HERE, null, null, null));
        assertKeys(line, "at", "cause", "by", "job");
        assertEquals(Arrays.asList(null, null, null),
                Arrays.asList(line.get("cause"), line.get("by"), line.get("job")));
    }

    @Test
    void companionReturnedHasItsPlace_atTier0() {
        Map<String, Object> line = onlyLineAfter(LifeEvent.returned(HERE));
        assertKeys(line, "at");
        assertEquals(Map.of("world", "world", "x", 120, "y", 64, "z", -310), line.get("at"));
    }

    @Test
    void anErrorHasItsCode_atTier0() {
        Map<String, Object> line = onlyLineAfter(LifeEvent.error(KnownError.BODY_REFUSED));
        assertKeys(line, "code");
        assertEquals("body-refused", line.get("code"));
    }

    /** An error may be why no companion came; nothing else happens to one that is not there. */
    @Test
    void ofACompanionTheLoopDoesNotKnowOnlyAnErrorIsWritten() {
        loop.happened("nobody", LifeEvent.returned(HERE));
        loop.happened("nobody", LifeEvent.error(KnownError.EARLIER_BODY));
        assertEquals(List.of("error"), kinds());
        assertEquals("nobody", onlyLineOf("error").get("companion"));
    }

    @Test
    void everyLineIsMadeAtTheTimeOfItsStep() {
        companionHere();
        moveClock(Duration.ofMillis(5));
        request("a");
        moveClock(Duration.ofMillis(7));
        delivered();
        assertEquals(List.of(T0, "2026-12-06T10:15:30.125Z", "2026-12-06T10:15:30.132Z", "2026-12-06T10:15:30.132Z"),
                lines().stream().map(line -> line.get("t")).toList());
        assertEquals(List.of("companion_made", "event_made", "attached", "event_sent"), kinds());
    }

    // ---- text the AI or the app sent is cut at 64 characters, as model is ----

    private static final String LONG = "x".repeat(80);
    private static final String CUT = "x".repeat(64);

    @Test
    void anEventIdTheAiSentIsCutAt64() {
        companionHere();
        order(LONG, "hold");
        assertEquals(CUT, onlyLineOf("order_received").get("event_id"));
    }

    @Test
    void aWordTheAiSentIsCutAt64() {
        companionHere();
        order("1-9", LONG);
        assertEquals(CUT, onlyLineOf("order_received").get("word"));
    }

    @Test
    void aKindTheAiSentIsCutAt64() {
        companionHere();
        order("1-9", "gather", "kind", LONG);
        assertEquals(CUT, onlyLineOf("order_received").get("kind"));
    }

    @Test
    void aCountThatIsNotANumberIsCutAt64_andANumberIsKept() {
        companionHere();
        order("1-9", "gather", "kind", "wood", "count", LONG);
        order("1-8", "gather", "kind", "wood", "count", 12L);
        assertEquals(List.of(CUT, 12L), linesOf("order_received").stream().map(line -> line.get("count")).toList());
    }

    @Test
    void theServerBusyLinesEventAndWordAreCutAt64() {
        companionHere();
        game.mainThreadBusy = true;
        order(LONG, LONG);
        Map<String, Object> busy = onlyLineOf("server_busy");
        assertEquals(List.of(CUT, CUT), List.of(busy.get("event_id"), busy.get("word")));
    }

    /** Contract, section 5, "Text the AI or the app sent": a value that is not text is written as it was sent. */
    @Test
    void anEventIdThatIsNotTextIsWrittenAsSent_onTheOrderReceivedLine() {
        companionHere();
        order(123L, "hold");
        assertEquals(123L, onlyLineOf("order_received").get("event_id"));
    }

    @Test
    void anEventIdThatIsNotTextIsWrittenAsSent_onTheServerBusyLine() {
        companionHere();
        game.mainThreadBusy = true;
        order(123L, "hold");
        assertEquals(123L, onlyLineOf("server_busy").get("event_id"));
    }

    @Test
    void theClientsNameAndVersionAreCutAt64() {
        loop.clientConnected(Map.of("name", LONG, "version", LONG));
        assertEquals(client(CUT, CUT), onlyLineOf("client_connected").get("client"));
    }

    // ---- criterion 8: an event dropped as it arrives is made first ----

    @Test
    void anEventDroppedAsItArrivesHasItsEventMadeLineBeforeItsEventDroppedLine() {
        Loop small = new Loop(game, 1, WAIT, HAND_OFF);
        game.candidates.add(KEY);
        small.companionMade(KEY, DecisionLines.Made.JOINED);
        small.raise(KEY, new EventDetail.Request(PersonText.byOwner("keeps its place")));
        game.logged.clear();
        small.raise(KEY, new EventDetail.Timer());
        assertEquals(List.of("event_made", "event_dropped"), kinds());
        Map<String, Object> made = lines().get(0);
        Map<String, Object> dropped = lines().get(1);
        assertEquals("timer", made.get("kind"));
        assertEquals(made.get("event_id"), dropped.get("event_id"));
        assertEquals("queue_full", dropped.get("why"));
    }

    @Test
    void aRequestThatDropsTheOldestRequestIsMadeThenTheOldIsDropped() {
        Loop small = new Loop(game, 1, WAIT, HAND_OFF);
        game.candidates.add(KEY);
        small.companionMade(KEY, DecisionLines.Made.JOINED);
        small.raise(KEY, new EventDetail.Request(PersonText.byOwner("first")));
        game.logged.clear();
        small.raise(KEY, new EventDetail.Request(PersonText.byOwner("second")));
        assertEquals(List.of("event_made", "event_dropped"), kinds());
        assertEquals("1-2", lines().get(0).get("event_id"));
        assertEquals("1-1", lines().get(1).get("event_id"));
    }

    // ---- criterion 9: which rows write a table_row line ----

    @Test
    void row1WritesOneLineForEachOrderWeighed_withTheTriageTablesAnswer() {
        companionHere();
        game.logged.clear();
        for (Triage.Decision answer : Triage.Decision.values()) {
            loop.triaged(KEY, answer);
        }
        assertEquals(Arrays.stream(Triage.Decision.values()).map(answer -> answer.name().toLowerCase()).toList(),
                linesOf("table_row").stream().map(line -> line.get("decision")).toList());
        linesOf("table_row").forEach(line -> assertEquals("1", line.get("row")));
    }

    @Test
    void row2WritesOneLineWhenTheJobIsSetAside() {
        assertEquals(List.of(new LogRow("2", "set_job_aside")), rowsFor(CompanionEvents.Decision.SET_JOB_ASIDE));
    }

    @Test
    void row4WritesOneLineWhenTheNextErrandStarts() {
        assertEquals(List.of(new LogRow("4", "start_next")), rowsFor(CompanionEvents.Decision.START_NEXT));
    }

    @Test
    void rows3And5And5aWriteNone_theirAnswerBeingCarriedOutByTheErrandsAndTheIdleTicks() {
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.STOP_JOB_FOR_GOOD));
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.TAKE_UP_OLDEST_NEAR));
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.WAIT_FOR_OWNER_NEAR));
    }

    @Test
    void rows3aAnd6And13And14AndRow1sOwnAnswerWriteNoTableRow() {
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.CARRY_ON));
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.ESCALATE_GOAL_FINISHED));
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.ESCALATE_TIMER));
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.NO_ROW));
        assertEquals(List.of(), rowsFor(CompanionEvents.Decision.USE_TRIAGE), "row 1's line carries the triage's "
                + "answer");
    }

    /**
     * A hundred ticks with the owner far and a tidy job in hand: the table, asked each tick as the workload asks it,
     * answers row 3a each time, and no line is made.
     */
    @Test
    void aHundredTicksWithTheOwnerFarMakeNoLine() {
        companionHere();
        game.logged.clear();
        CompanionEvents.State tidyJob = new CompanionEvents.State(Triage.JobInHand.TIDY, true, false,
                CompanionEvents.Waiting.NOTHING);
        for (int tick = 0; tick < 100; tick++) {
            loop.tableAnswered(KEY, CompanionEvents.decide(CompanionEvents.Event.OWNER_FAR, tidyJob));
        }
        assertEquals(List.of(), lines());
    }

    @Test
    void row14WithNoAiAsksTheOwnerWithOneAskOwnerLine() {
        companionHere();
        game.logged.clear();
        loop.askOwner(KEY, new Escalation.Asked.TheOwner("craft"));
        assertEquals(List.of(new LogRow("14", "ask_owner")), tableRows());
        assertEquals(List.of(new Escalation.Asked.TheOwner("craft")), game.askedOwner);
    }

    @Test
    void row14WithAnAiIsItsEventMadeLineAtTier1_andNoTableRow() {
        companionHere();
        loop.waitForEvent();
        game.logged.clear();
        loop.raiseIfDriven(KEY, new EventDetail.NoRowMatches("new_order"), new Escalation.Asked.TheOwner("craft"));
        assertEquals(List.of("event_made"), kinds());
        assertEquals(1, onlyLineOf("event_made").get("tier"));
    }

    @Test
    void row14ForATypedOrderWithNoAiFoundAsItIsQueuedAsksTheOwnerWithOneLine() {
        companionHere();
        game.logged.clear();
        loop.raiseIfDriven(KEY, new EventDetail.NoRowMatches("new_order"), new Escalation.Asked.TheOwner("craft"));
        assertEquals(List.of(new LogRow("14", "ask_owner")), tableRows());
        assertEquals(List.of(), linesOf("event_made"));
    }

    @Test
    void aNoRowMatchesKeptFromAGoneAiAsksTheOwnerWithOneLine() {
        companionHere();
        loop.waitForEvent();
        loop.raise(KEY, new EventDetail.NoRowMatches("new_order"), new Escalation.Asked.TheOwner("craft"));
        loop.stop();
        game.logged.clear();
        loop.askWhetherGone(game.now);
        assertEquals(List.of(new LogRow("14", "ask_owner")), tableRows());
    }

    @Test
    void aTableRowForACompanionTheLoopDoesNotKnowWritesNoLine() {
        loop.triaged("nobody", Triage.Decision.OBEY_NOW);
        loop.tableAnswered("nobody", CompanionEvents.Decision.START_NEXT);
        assertEquals(List.of(), lines());
    }

    private record LogRow(Object row, Object decision) {
    }

    private List<LogRow> tableRows() {
        return linesOf("table_row").stream().map(line -> new LogRow(line.get("row"), line.get("decision"))).toList();
    }

    private List<LogRow> rowsFor(CompanionEvents.Decision answer) {
        game.logged.clear();
        if (game.candidates.isEmpty()) {
            companionHere();
            game.logged.clear();
        }
        loop.tableAnswered(KEY, answer);
        return tableRows();
    }

    // ---- criterion 4: players' text and secrets ----

    private static final String PLAYERS_WORDS = "players-words-only-here";
    private static final Set<String> EVERY_KIND = Arrays.stream(LogLine.Kind.values()).map(LogLine.Kind::wire)
            .collect(Collectors.toCollection(TreeSet::new));

    /**
     * Every line kind is made once at least, with the owner's words in the one place the game takes text a player
     * wrote; the walk names every field, at any depth, that holds those words. The contract, section 5: "Only the
     * owner's words of a request, in its event_made line."
     */
    @Test
    void theOnlyFieldThatHoldsTextAPlayerWroteIsTheRequestsWordsOnItsEventMadeLine() throws Exception {
        everyLineKind();
        Set<String> kindsMade = new TreeSet<>(kinds());
        assertEquals(EVERY_KIND, kindsMade, "the walk must see every line kind");
        Set<String> holding = new TreeSet<>();
        for (Map<String, Object> line : lines()) {
            walk("event_made".equals(line.get("line")) ? "event_made:" + line.get("kind") : (String) line.get("line"),
                    line, holding);
        }
        assertEquals(Set.of("event_made:request.words.text"), holding);
    }

    /** No line kind has a field for a secret: decision 6 creates none. */
    @Test
    void noLineKindHasAFieldForASecret() throws Exception {
        everyLineKind();
        assertEquals(EVERY_KIND, new TreeSet<>(kinds()), "the walk must see every line kind");
        Set<String> names = new TreeSet<>();
        lines().forEach(line -> names(line, names));
        Set<String> secretLike = names.stream()
                .filter(name -> List.of("secret", "token", "password", "key", "credential", "auth", "cookie")
                        .stream().anyMatch(name.toLowerCase()::contains))
                .collect(Collectors.toCollection(TreeSet::new));
        assertEquals(Set.of(), secretLike, "every field name: " + names);
    }

    private void everyLineKind() throws Exception {
        Loop longWait = new Loop(game, 1, Duration.ofSeconds(30), HAND_OFF);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        longWait.clientConnected(CLIENT);
        Future<Map<String, Object>> first = calls.submit(longWait::waitForEvent);
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!longWait.hasOpenWait() && System.nanoTime() < giveUp) {
            Thread.sleep(1);
        }
        Future<Map<String, Object>> second = calls.submit(longWait::waitForEvent);
        first.get(5, TimeUnit.SECONDS);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner(PLAYERS_WORDS)));
        @SuppressWarnings("unchecked")
        Object eventId = ((Map<String, Object>) second.get(5, TimeUnit.SECONDS).get("event")).get("event_id");
        longWait.raise(KEY, new EventDetail.GoalFinished("gather "
                + "wood", EventDetail.ReasonCode.COUNT_REACHED, "done", "8"));
        longWait.raise(KEY, new EventDetail.Timer());
        Map<String, Object> inputs = new HashMap<>(Map.of("event_id", eventId, "word", "hold"));
        longWait.giveOrder(inputs);
        longWait.triaged(KEY, Triage.Decision.OBEY_NOW);
        longWait.typedOrderRaisedVersion(KEY, TypedOrder.of("follow", Outcome.DONE));
        game.mainThreadBusy = true;
        longWait.getStatus();
        game.mainThreadBusy = false;
        longWait.raise(KEY, new EventDetail.NoRowMatches("owner_far"));
        longWait.stop();
        longWait.happened(KEY, LifeEvent.jobEnded(new EventDetail.GoalFinished("gather wood",
                EventDetail.ReasonCode.COUNT_REACHED, "done", "8")));
        longWait.happened(KEY, LifeEvent.died(HERE, "minecraft:fall", null,
                new Snapshot.Job("gather wood", "gathering wood", "")));
        longWait.happened(KEY, LifeEvent.returned(HERE));
        longWait.happened(KEY, LifeEvent.error(KnownError.UNKNOWN));
        longWait.companionEnded(KEY, DecisionLines.Ended.SERVER_STOP);
    }

    private static void walk(String path, Object value, Set<String> holding) {
        if (value instanceof Map<?, ?> map) {
            map.forEach((name, inner) -> walk(path + "." + name, inner, holding));
        } else if (value instanceof List<?> list) {
            list.forEach(inner -> walk(path + "[]", inner, holding));
        } else if (value instanceof String text && text.contains(PLAYERS_WORDS)) {
            holding.add(path);
        }
    }

    private static void names(Object value, Set<String> names) {
        if (value instanceof Map<?, ?> map) {
            map.forEach((name, inner) -> {
                names.add(String.valueOf(name));
                names(inner, names);
            });
        } else if (value instanceof List<?> list) {
            list.forEach(inner -> names(inner, names));
        }
    }
}
