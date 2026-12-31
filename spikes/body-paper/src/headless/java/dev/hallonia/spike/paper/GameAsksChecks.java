package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents.Decision;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.GameTime;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.DecisionLogFile;
import dev.hallonia.spike.core.loop.EventKind;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.QueuedEvent;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.transport.GsonJson;
import dev.hallonia.spike.paper.workload.Workload;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Story S0.2.3 of the Epic 0 design, "The game asks", as an AI app and the owner would meet it: an errand that ends
 * with nothing waiting reaches a waiting AI as {@code goal_finished} (spike E-06, section 5, row 6; the loop contract,
 * section 2); with no AI driving the companion nothing is raised and nothing new is said (open point f2; decision 28,
 * extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3 (Proposed), for a companion the calls do not act on);
 * jobs waiting only out of range raise nothing (row 5a, open point k); an order typed before the AI waits drops a
 * queued goal-finished event (contract N5); the workload acts on whatever its table answers; an answer of no row is
 * written to the server's log whoever is asked.
 *
 * <p>Expected values are written out here, from the contract's section 2 (the fields), the stop lines the gathering
 * checks read in full, and the typed command's lines (the contract's section 3, as S0.2.2 wrote them out).
 *
 * <p>How each set-up came to be: each check starts a loop of its own through the one method the plugin's start-up calls,
 * on a free loopback port, never 25580, with the wait timer at 5 seconds, and a demo told of it ({@link AiOrderChecks}'s
 * harness); stand-in players join that demo and type the orders a player types. Where a check gives a companion an events
 * table of its own, the companion is a stand-in made as {@code /companion fresh} makes one and told to that loop as the
 * demo tells it ({@link LoopChecks.StandInCompanion}); their orders go through the one entry point the typed command and the
 * AI's order reach ({@link CompanionOrders}). Ripe wheat, where there is any, is planted by the check, as the harvest
 * checks plant it; a job set aside out of range is a stand-in errand put in hand directly and set aside by a typed
 * {@code follow}, and the owner and the body are then moved directly, each said where it is done. The AI's calls go over
 * HTTP to 127.0.0.1 from a thread of the check's own; what is waited for in the game is waited for in its ticks. Nothing
 * a player built is touched.
 */
final class GameAsksChecks {
    /** The wait timer ran out with nothing for the one companion (contract, section 1). */
    private static final Map<String, Object> NOTHING_YET = Map.of("nothing_yet", true, "companion", "here");
    /** {@code /companion gather crops 1}: the started line (contract, section 3), for one plant. */
    private static final String WILL_HARVEST_1 = "Ranger will harvest 1 ripe plant within 16 blocks of you. They plant each"
            + " one again. /companion follow brings them back to you and sets the job aside until /companion resume.";
    /** {@code /companion gather wood 1}: the started line (contract, section 3), for one log. */
    private static final String WILL_GATHER_1 = "Ranger will gather 1 log from trees within 16 blocks of you. They take only a"
            + " tree they can take whole, and replant it. /companion follow brings them back to you and sets the job aside"
            + " until /companion resume.";
    /** No tree in range: the wood errand's stop line, as the gathering checks read it. */
    private static final String NO_TREE = "Ranger has stopped gathering wood: there is no tree they can cut within 16 blocks"
            + " of you. They picked up 0 logs.";
    /** {@code /companion gather crops 2}: the started line (contract, section 3). */
    private static final String WILL_HARVEST_2 = "Ranger will harvest 2 ripe plants within 16 blocks of you. They plant each"
            + " one again. /companion follow brings them back to you and sets the job aside until /companion resume.";
    /** The count reached: the crops errand's stop line, as the harvest checks read it. */
    private static final String HARVESTED_2 = "Ranger has stopped gathering crops: they have harvested the plants you asked for."
            + " They harvested 2 plants.";
    /** No ripe crop in range: the crops errand's stop line. */
    private static final String NO_CROP = "Ranger has stopped gathering crops: there is no ripe crop within 16 blocks of you."
            + " They harvested 0 plants.";
    /** The line an order the triage table cannot weigh has always had, for {@code follow}. */
    private static final String CANNOT_WEIGH_FOLLOW = "Ranger does not know how urgent or important \"follow\" is against"
            + " their other work, so they have done nothing about it.";
    /** The second player, whom the {@code owner} setting names in {@link OtherPlayersGatherRaisesNothing}. */
    private static final String SECOND_NAME = "stand-in-two";
    /** Ripe wheat, the game's top age. */
    private static final int RIPE = 7;
    /**
     * Clock time for one HTTP answer from the endpoint. The wait timer is 5 seconds and every other tool answers within
     * the main thread's 2-second limit, so only a server that has hung reaches 10 seconds.
     */
    private static final long HTTP_LIMIT_SECONDS = 10;

    private GameAsksChecks() {
    }

    static List<Check> all() {
        return List.of(
                new GoalFinishedWhenTheCountIsReached(),
                new GoalFinishedForAnEarlyStop(),
                new NoAiAttachedNothingRaised(),
                new JobsOutOfRangeRaiseNothing(),
                new TypedOrderDropsGoalFinished(),
                new WorkloadFollowsItsTable(),
                new NoRowForAnOrderIsLogged(),
                new OtherPlayersGatherRaisesNothing(),
                new TimerReachesTheWaitingAi());
    }

    /** A check of this story: the scene ticks while the AI plays, and what the AI's side waits for in the game, it waits for by ticks. */
    private abstract static class GameAsksCheck extends AiOrderChecks.AiPlayCheck {
        private final Queue<Waiter> waiters = new ConcurrentLinkedQueue<>();
        AiOrderChecks.TypedScene owner;

        /** Something the AI's side waits for, asked on the main thread each tick until it holds. */
        private record Waiter(BooleanSupplier holds, CompletableFuture<Void> held) {
        }

        @Override
        final void everyTick(int tick) {
            tickTheScene();
            waiters.removeIf(waiter -> {
                if (waiter.holds().getAsBoolean()) {
                    waiter.held().complete(null);
                    return true;
                }
                return false;
            });
        }

        /** Each tick, on the main thread: the demo's companions by default. */
        void tickTheScene() {
            own.demo.tick();
        }

        /**
         * Until this holds on a tick of the game, asked on the main thread after the scene has ticked. Clock time only
         * guards against a server that has stopped: the check's whole allowance of ticks at the game's normal rate.
         */
        void untilOnATick(BooleanSupplier holds, String what) throws Exception {
            CompletableFuture<Void> held = new CompletableFuture<>();
            waiters.add(new Waiter(holds, held));
            try {
                held.get(timeoutTicks() / GameTime.TICKS_PER_SECOND, TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException stopped) {
                throw new IllegalStateException("the game never got to: " + what, stopped);
            }
        }

        void untilTheErrandHasEnded(DemoCompanion companion) throws Exception {
            untilOnATick(() -> !companion.workload().hasErrand(), "the errand's end");
        }

        /**
         * The event the errand's end raised: once it has ended, the open wait call's answer, or, if that call's timer ran
         * out first, the next wait call's, which returns the queued event at once.
         */
        @SuppressWarnings("unchecked")
        Map<String, Object> eventOnceEnded(CompletableFuture<Map<String, Object>> open, DemoCompanion companion)
                throws Exception {
            untilTheErrandHasEnded(companion);
            Map<String, Object> answer = open.get(HTTP_LIMIT_SECONDS, TimeUnit.SECONDS);
            if (NOTHING_YET.equals(answer)) {
                answer = call("wait_for_event", Map.of());
            }
            if (!(answer.get("event") instanceof Map<?, ?> event)) {
                throw new IllegalStateException("the wait calls answered " + answer + ", not an event");
            }
            return (Map<String, Object>) event;
        }

        List<String> queuedKinds(String key) throws Exception {
            return onMain(() -> own.loop().loop().queued(key).stream().map(QueuedEvent::kind).map(EventKind::wire).toList());
        }

        /** Row 6's fields, against the contract's section 2. */
        void expectGoalFinished(Map<String, Object> event, String reasonCode, String reason, String tally) {
            expectEqual("goal_finished", event.get("kind"), "kind");
            expectEqual("gather crops", event.get("errand"), "errand");
            expectEqual(reasonCode, event.get("reason_code"), "reason_code");
            expectEqual(reason, event.get("reason"), "reason");
            expectEqual(tally, event.get("tally"), "tally");
            expect(event.get("snapshot") instanceof Map<?, ?>, "no snapshot: " + event);
            seen.add("event " + event.get("event_id") + " " + event.get("kind") + " errand " + event.get("errand") + ", "
                    + event.get("reason_code") + ", reason \"" + event.get("reason") + "\", tally \"" + event.get("tally") + "\"");
        }
    }

    /** A check whose companion is a stand-in with an events table of the check's own, told to the check's loop. */
    private abstract static class OwnTableCheck extends GameAsksCheck {
        LoopChecks.StandInCompanion standIn;
        private Arena arena;

        /** The table this check's companion is given. */
        abstract CompanionEvents.Table table();

        @Override
        void setUp(Arena where) {
            arena = where;
            standIn = LoopChecks.StandInCompanion.beside(arena, table());
            standIn.registerWith(own.loop(), ending);
        }

        @Override
        void tickTheScene() {
            standIn.tick(arena);
        }

        /** An order through the one entry point the typed command and the AI's order reach, on the main thread. */
        OrderResult order(LoopChecks.StandInCompanion who, OrderWord word, Map<String, ?> arguments,
                          CompanionOrders.WhenRefused whoGaveIt) throws Exception {
            return onMain(() -> CompanionOrders.apply(who.companion(), word, arguments, whoGaveIt));
        }
    }

    // ---- criterion 1: row 6 ----

    private static final class GoalFinishedWhenTheCountIsReached extends GameAsksCheck {
        @Override
        public String id() {
            return "loop_goal_finished_count_reached";
        }

        @Override
        public String claim() {
            return "A gather that reaches its count with nothing waiting gives the waiting AI goal_finished with the errand's "
                    + "name, count_reached, and the stop line's reason and tally; the owner hears the started and stop lines only";
        }

        @Override
        void setUp(Arena arena) {
            GatherChecks.HarvestCheck.plantWheat(arena, RIPE, RIPE);
            ending.onEnd(() -> GatherChecks.HarvestCheck.drainWheatRow(arena, 0));
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            CompletableFuture<Map<String, Object>> waiting = callInTheBackground("wait_for_event");
            untilAWaitIsOpen();
            int heard = heardCount(owner);
            onMain(() -> owner.type("gather", "crops", "2"));
            Map<String, Object> event = eventOnceEnded(waiting, onMain(owner::companion));
            expectGoalFinished(event, "count_reached", "they have harvested the plants you asked for", "They harvested 2 plants.");
            // The typed gather raised the version from 0 (contract, section 6), before the errand ended.
            expectEqual(1L, event.get("version"), "version");
            expectEqual(List.of(WILL_HARVEST_2, HARVESTED_2), heardSince(owner, heard), "lines the owner heard");
        }
    }

    /**
     * No ripe crop within 16 blocks: the arena is built of stone with nothing growing on it, and this check plants
     * nothing; the nearest other arena is 96 blocks along +X, and the ground outside the arenas is the world's own, far
     * below the arena's floor at y 100 and so out of the companion's search.
     */
    private static final class GoalFinishedForAnEarlyStop extends GameAsksCheck {
        @Override
        public String id() {
            return "loop_goal_finished_early_stop_code";
        }

        @Override
        public String claim() {
            return "A gather that stops early, no ripe crop within 16 blocks, gives the waiting AI goal_finished with "
                    + "nothing_in_reach and the stop line's reason and tally; typed for one plant, the owner is sent its started "
                    + "line, \"Ranger will harvest 1 ripe plant within 16 blocks of you. ...\", and the stop line";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            CompletableFuture<Map<String, Object>> waiting = callInTheBackground("wait_for_event");
            untilAWaitIsOpen();
            int heard = heardCount(owner);
            onMain(() -> owner.type("gather", "crops", "1"));
            Map<String, Object> event = eventOnceEnded(waiting, onMain(owner::companion));
            expectGoalFinished(event, "nothing_in_reach", "there is no ripe crop within 16 blocks of you",
                    "They harvested 0 plants.");
            List<String> lines = heardSince(owner, heard);
            expectEqual(List.of(WILL_HARVEST_1, NO_CROP), lines, "lines the owner heard");
            seen.add("the owner heard " + lines);
        }
    }

    // ---- criterion 4: no AI attached ----

    /**
     * No ripe crop and no tree within 16 blocks, for the arena's reasons in {@link GoalFinishedForAnEarlyStop}: each gather
     * typed here stops at once with nothing in reach.
     */
    private static final class NoAiAttachedNothingRaised extends GameAsksCheck {
        @Override
        public String id() {
            return "loop_goal_finished_with_no_ai_raises_nothing";
        }

        @Override
        public String claim() {
            return "With no AI ever attached, a gather that ends with nothing waiting queues nothing and tells the owner nothing "
                    + "beyond its started and stop lines, and the first wait call gets nothing yet; a typed gather wood 1 after it, "
                    + "with no tree in reach, the same, the started line sent to the owner being \"Ranger will gather 1 log from "
                    + "trees within 16 blocks of you. ...\"";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            expect(!own.loop().loop().isAttached(), "attached before any wait call");
            int heard = heardCount(owner);
            onMain(() -> owner.type("gather", "crops", "2"));
            untilTheErrandHasEnded(onMain(owner::companion));
            // Wood for one log, with no tree in reach: the started line a player is sent for a count of one (SES-13, line 1).
            onMain(() -> owner.type("gather", "wood", "1"));
            untilTheErrandHasEnded(onMain(owner::companion));
            expectEqual(List.of(), queuedKinds(owner.key()), "events queued");
            List<String> lines = heardSince(owner, heard);
            expectEqual(List.of(WILL_HARVEST_2, NO_CROP, WILL_GATHER_1, NO_TREE), lines, "lines the owner heard");
            Map<String, Object> first = call("wait_for_event", Map.of());
            expectEqual(NOTHING_YET, first, "the first wait call");
            expectEqual(List.of(WILL_HARVEST_2, NO_CROP, WILL_GATHER_1, NO_TREE), heardSince(owner, heard),
                    "lines the owner heard after the wait");
            expectEqual(Stance.Order.FOLLOW, onMain(() -> owner.companion().order()), "order");
            seen.add("nothing queued; the owner heard the started and stop lines only, " + lines + "; the first wait answered "
                    + first);
        }
    }

    // ---- criterion 5: row 5a, open point k ----

    private static final class JobsOutOfRangeRaiseNothing extends GameAsksCheck {
        private Arena arena;

        @Override
        public String id() {
            return "loop_jobs_out_of_range_raise_nothing";
        }

        @Override
        public String claim() {
            return "With an AI attached, an errand that ends while a job waits only beyond 16 blocks of the owner raises no "
                    + "event: the next wait call gets nothing yet, and the owner is told once where the job waits";
        }

        @Override
        void setUp(Arena where) {
            arena = where;
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            expectEqual(NOTHING_YET, call("wait_for_event", Map.of()), "the wait call that attaches the AI");
            onMain(() -> {
                // A stand-in errand put in hand directly, set aside by a typed follow where the body stands.
                owner.companion().start(new LoopChecks.Chores("far chores"));
                owner.type("follow");
                // The owner, then the body beside them, moved directly 20 blocks along +X.
                owner.player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX + 20, 0, Arena.FACING_PLUS_X));
                owner.companion().body().teleport(arena.at(ScriptedCompanionCheck.OWNER_DX + 19, 0, Arena.FACING_PLUS_X));
            });
            expectEqual(1, onMain(() -> owner.companion().workload().waitingJobs()), "jobs waiting");
            int heard = heardCount(owner);
            onMain(() -> owner.type("gather", "crops", "2"));
            DemoCompanion companion = onMain(owner::companion);
            untilTheErrandHasEnded(companion);
            // The out-of-range line is told on the idle tick after the errand's end (row 5a, carried out by idle ticks).
            untilOnATick(() -> owner.heardSince(heard).size() >= 3, "the out-of-range line");
            Map<String, Object> next = call("wait_for_event", Map.of());
            expectEqual(NOTHING_YET, next, "the next wait call");
            expectEqual(List.of(), queuedKinds(owner.key()), "events queued");
            List<String> lines = heardSince(owner, heard);
            List<String> outOfRange = lines.stream().filter(line -> line.startsWith("Ranger has far chores waiting ")
                    && line.endsWith(". They go back to it when you are within 16 blocks of it.")).toList();
            expectEqual(1, outOfRange.size(), "out-of-range lines in " + lines);
            expect(lines.size() == 3 && lines.get(0).equals(WILL_HARVEST_2) && lines.get(1).equals(NO_CROP),
                    "lines the owner heard: " + lines);
            seen.add("the errand ended with one job waiting out of range; the next wait answered " + next + "; owner heard "
                    + lines);
        }
    }

    // ---- contract N5 ----

    private static final class TypedOrderDropsGoalFinished extends GameAsksCheck {
        @Override
        public String id() {
            return "loop_typed_order_drops_goal_finished";
        }

        @Override
        public String claim() {
            return "A goal_finished queued while the AI is not waiting is dropped when the owner types an order before the AI "
                    + "waits again, so the AI's next wait gets nothing yet";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            expectEqual(NOTHING_YET, call("wait_for_event", Map.of()), "the wait call that attaches the AI");
            onMain(() -> owner.type("gather", "crops", "2"));
            untilTheErrandHasEnded(onMain(owner::companion));
            expectEqual(List.of("goal_finished"), queuedKinds(owner.key()), "events queued once the errand ended");
            onMain(() -> owner.type("hold"));
            expectEqual(List.of(), queuedKinds(owner.key()), "events queued after the typed hold");
            Map<String, Object> next = call("wait_for_event", Map.of());
            expectEqual(NOTHING_YET, next, "the AI's next wait call");
            seen.add("goal_finished queued, dropped by the typed hold; the next wait answered " + next);
        }
    }

    // ---- the table decides, and the workload acts on its answer ----

    /**
     * The workload acts on whatever its table answers (the Epic 0 design, S0.2.3): this companion's table answers row 6's
     * state, an ended errand with nothing waiting, with "escalate" (no row), and the core's table everywhere else. A gather
     * that reaches its count then queues {@code no_row_matches} with {@code what} {@code errand_ended}, and no
     * {@code goal_finished}; the answer of no row is written to the server's log as well, with an AI attached. The table is
     * the check's own; in play every companion has the core's.
     */
    private static final class WorkloadFollowsItsTable extends OwnTableCheck {
        @Override
        public String id() {
            return "loop_workload_follows_its_table";
        }

        @Override
        public String claim() {
            return "Given a table that answers row 6's state with no row, a gather that reaches its count queues no_row_matches "
                    + "with what errand_ended and no goal_finished, and the line \"no row matches: errand ended\" is logged";
        }

        @Override
        CompanionEvents.Table table() {
            return (event, state) -> event == Event.ERRAND_ENDED && !state.nextErrandWaits() && state.waiting() == Waiting.NOTHING
                    ? Decision.NO_ROW
                    : CompanionEvents.TABLE.decide(event, state);
        }

        @Override
        void setUp(Arena arena) {
            GatherChecks.HarvestCheck.plantWheat(arena, RIPE, RIPE);
            ending.onEnd(() -> GatherChecks.HarvestCheck.drainWheatRow(arena, 0));
            super.setUp(arena);
        }

        @Override
        void play() throws Exception {
            untilOnATick(() -> standIn.companion().body() != null, "the companion's arrival");
            expectEqual(NOTHING_YET, call("wait_for_event", Map.of()), "the wait call that attaches the AI");
            OrderResult started = order(standIn, OrderWord.GATHER, Map.of("kind", "crops", "count", 2L),
                    CompanionOrders.WhenRefused.TYPED);
            expectEqual(dev.hallonia.spike.core.loop.Outcome.STARTED, started.outcome(), "the gather's outcome");
            untilTheErrandHasEnded(standIn.companion());
            List<QueuedEvent> queued = onMain(() -> own.loop().loop().queued(standIn.key()));
            List<Map<String, Object>> events = queued.stream().map(QueuedEvent::toMap).toList();
            expectEqual(1, events.size(), "events queued: " + events);
            if (events.size() == 1) {
                expectEqual("no_row_matches", events.getFirst().get("kind"), "kind");
                expectEqual("errand_ended", events.getFirst().get("what"), "what");
            }
            String log = onMain(standIn::log);
            expect(log.contains("no row matches: errand ended"), "no line \"no row matches: errand ended\" in " + log);
            seen.add("queued " + queued + "; logged the no-row line");
        }
    }

    /**
     * An answer of no row is written to the server's log where the table is asked, whoever is asked (E-06, row 14:
     * "for the other events one line in the server's log"; as before the table escalated): here for an order. Both
     * companions' tables answer every new order with no row, and the core's table everywhere else. One companion has no
     * loop: the owner's order is refused, the owner hears the line the typed command has always given, and the log line is
     * written. The other is driven by an attached AI: the AI's own order is refused as a word they cannot take, nothing is
     * raised and the owner told nothing, and the log line is written too.
     */
    private static final class NoRowForAnOrderIsLogged extends OwnTableCheck {
        private LoopChecks.StandInCompanion noLoop;
        private Arena arena;

        @Override
        public String id() {
            return "loop_no_row_for_an_order_is_logged";
        }

        @Override
        public String claim() {
            return "With a table that weighs no order, the owner's follow with no AI gets the cannot-weigh line and the AI's own "
                    + "follow is refused_unknown_word raising nothing, and for each \"no row matches: new order\" is logged";
        }

        @Override
        CompanionEvents.Table table() {
            return (event, state) -> event == Event.NEW_ORDER ? Decision.NO_ROW : CompanionEvents.TABLE.decide(event, state);
        }

        @Override
        void setUp(Arena where) {
            arena = where;
            super.setUp(arena);
            noLoop = LoopChecks.StandInCompanion.beside(arena, table());
            ending.onEnd(noLoop.companion()::remove);
        }

        @Override
        void tickTheScene() {
            super.tickTheScene();
            noLoop.tick(arena);
        }

        @Override
        void play() throws Exception {
            untilOnATick(() -> standIn.companion().body() != null && noLoop.companion().body() != null,
                    "the companions' arrival");
            OrderResult typed = order(noLoop, OrderWord.FOLLOW, Map.of(), CompanionOrders.WhenRefused.TYPED);
            expectEqual(dev.hallonia.spike.core.loop.Outcome.REFUSED_UNKNOWN_WORD, typed.outcome(), "the owner's follow, no AI");
            expectEqual(List.of(CANNOT_WEIGH_FOLLOW), onMain(() -> noLoop.owner().told()), "lines the owner heard, no AI");
            expect(onMain(noLoop::log).contains("no row matches: new order"), "no no-row line for the owner's follow: "
                    + onMain(noLoop::log));
            expectEqual(NOTHING_YET, call("wait_for_event", Map.of()), "the wait call that attaches the AI");
            OrderResult byTheAi = order(standIn, OrderWord.FOLLOW, Map.of(), CompanionOrders.WhenRefused.AI_ORDER);
            expectEqual(dev.hallonia.spike.core.loop.Outcome.REFUSED_UNKNOWN_WORD, byTheAi.outcome(), "the AI's follow");
            expectEqual(List.of(), onMain(() -> standIn.owner().told()), "lines the owner heard for the AI's follow");
            expectEqual(List.of(), queuedKinds(standIn.key()), "events queued for the AI's follow");
            expect(onMain(standIn::log).contains("no row matches: new order"), "no no-row line for the AI's follow: "
                    + onMain(standIn::log));
            seen.add("owner's follow: " + typed.outcome() + ", the cannot-weigh line, logged; the AI's follow: "
                    + byTheAi.outcome() + ", nothing raised, logged");
        }
    }

    // ---- "driven": the companion the calls act on ----

    /**
     * Spike E-06's escalation target asks the AI "when an AI session drives the bot"; the Epic 0 design's decision 28,
     * extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3 (Proposed), treats a companion the calls do not act
     * on as having no AI. With the {@code owner} setting naming the second player, the first player's gather that ends
     * raises nothing for the AI; the named player's raises its goal_finished.
     */
    private static final class OtherPlayersGatherRaisesNothing extends GameAsksCheck {
        private AiOrderChecks.TypedScene named;

        @Override
        public String id() {
            return "loop_owner_setting_other_players_gather_raises_nothing";
        }

        @Override
        public String claim() {
            return "With the owner setting naming one of two players and an AI attached, the other player's gather that ends "
                    + "leaves that player's queue empty, while the named player's queues its goal_finished";
        }

        @Override
        String settings() {
            return "  owner: Stand-In-Two\n";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME, 0);
            named = AiOrderChecks.TypedScene.joined(arena, own.demo, SECOND_NAME, 4);
        }

        @Override
        void play() throws Exception {
            expectEqual(NOTHING_YET, call("wait_for_event", Map.of()), "the wait call that attaches the AI");
            onMain(() -> owner.type("gather", "crops", "2"));
            untilTheErrandHasEnded(onMain(owner::companion));
            expectEqual(List.of(), queuedKinds(owner.key()), "events queued for the player not named");
            onMain(() -> named.type("gather", "crops", "2"));
            untilTheErrandHasEnded(onMain(named::companion));
            expectEqual(List.of("goal_finished"), queuedKinds(named.key()), "events queued for the named player");
            seen.add("the player not named: nothing queued; the named player: goal_finished queued");
        }
    }

    // ---- criterion 2: row 13, from the once-a-second question to the event ----

    /**
     * E-06 row 13 end to end on the game side: the once-a-second question the loop's clock task asks
     * ({@link PaperLoopGame#askWhetherTimeHasPassed}) reaches the companion ({@link Workload#timePassed}), whose
     * workload asks its table ({@link Workload#timePassed}); the route gives an AI driving the companion a
     * {@code timer}, and the open wait call returns it. A loop built from settings cannot have an interval under a
     * minute ({@code nudge-minutes} is 1 to 60), so this check builds its own loop with the core's constructor and an
     * interval of 2 seconds, and asks the question itself every 20 ticks, as the task does; the task's being started
     * with the loop is {@code loop_clock_runs_with_the_loop}'s. When the timer comes is not judged here: the interval's
     * arithmetic is the core's unit tests'. How the set-up came to be: the Paper side of the loop's interface and the
     * loop are made by the check, with the default settings; the companion is a stand-in made as
     * {@code /companion fresh} makes one and told to that loop as the demo tells it; the wait call is the loop's own,
     * from a thread of the check's own, with no listener. A wait call whose timer runs out first answers "nothing yet",
     * and the check waits again, as an AI does, so a slow server only takes longer: the verdict is that a timer came,
     * or the check's own limit of ticks.
     */
    private static final class TimerReachesTheWaitingAi implements Check {
        /** The interval this check's loop is built with. */
        private static final Duration INTERVAL = Duration.ofSeconds(2);
        /** The wait timer, longer than the interval: the timer comes to the open call; the least the setting takes. */
        private static final Duration WAIT = Duration.ofSeconds(5);
        /** The main thread's limit for a hand-off (loop contract, section 6). */
        private static final Duration HAND_OFF = Duration.ofSeconds(2);
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private PaperLoopGame game;
        private Loop loop;
        private LoopChecks.StandInCompanion standIn;
        private CompletableFuture<Map<String, Object>> waiting;
        private int asked;
        private int nothingYet;

        @Override
        public String id() {
            return "loop_timer_reaches_the_waiting_ai";
        }

        @Override
        public String claim() {
            return "With an AI driving the companion, the once-a-second question asked once the loop's interval has "
                    + "run out gives the open wait call a timer event, through the companion and their workload table";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
                DecisionLogFile logFile = DecisionLogFile.in(CheckRecordFolders.fresh(), new GsonJson(),
                        plugin.getLogger()::warning);
                game = new PaperLoopGame(plugin, LoopSettings.DEFAULTS, logFile, java.time.InstantSource.system());
                loop = new Loop(game, LoopSettings.DEFAULTS.queueLength(), WAIT, HAND_OFF, INTERVAL);
                game.tell(loop);
                standIn = LoopChecks.StandInCompanion.beside(arena);
                ending.onEnd(standIn.companion()::remove);
                ending.onEnd(() -> game.ended(standIn.owner().id(), DecisionLines.Ended.LEFT));
                // A loop made by hand has no AiLoop to stop it, so the check closes its log itself, last, after the
                // companion's end line, as the plugin closes its own.
                ending.onEnd(logFile::close);
                game.made(standIn.owner().id(), StandInPlayer.NAME, standIn.companion(), standIn.owner(),
                        DecisionLines.Made.JOINED);
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> step(arena, tick));
        }

        private Outcome step(Arena arena, int tick) {
            standIn.tick(arena);
            if (waiting == null) {
                if (standIn.companion().body() != null) {
                    waiting = LoopHttp.inTheBackground(loop::waitForEvent);
                }
                return null;
            }
            if (tick % GameTime.TICKS_PER_SECOND == 0) {
                game.askWhetherTimeHasPassed();
                asked++;
            }
            if (!waiting.isDone()) {
                return null;
            }
            Map<String, Object> answer = waiting.join();
            if (NOTHING_YET.equals(answer)) {
                nothingYet++;
                waiting = LoopHttp.inTheBackground(loop::waitForEvent);
                return null;
            }
            boolean timer = answer.get("event") instanceof Map<?, ?> event && "timer".equals(event.get("kind"));
            String found = "a wait call answered " + answer + " after " + nothingYet + " answers of nothing yet, the"
                    + " question asked " + asked + " times";
            return timer ? Outcome.pass(found) : Outcome.fail(found);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out with no timer: " + nothingYet + " wait calls answered nothing yet, question"
                    + " asked " + asked + " times");
        }
    }
}
