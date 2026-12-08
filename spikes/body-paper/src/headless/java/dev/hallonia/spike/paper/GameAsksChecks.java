package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventKind;
import dev.hallonia.spike.core.loop.QueuedEvent;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Story S0.2.3 of the Epic 0 design, "The game asks", as an AI app and the owner would meet it: an errand that ends with
 * nothing waiting reaches a waiting AI as {@code goal_finished} (spike E-06, section 5, row 6; the loop contract, section
 * 2); with no AI attached nothing is raised and nothing new is said (open point f2); jobs waiting only out of range raise
 * nothing (row 5a, open point k); an order typed before the AI waits drops a queued goal-finished event (contract N5).
 *
 * <p>Expected values are written out here, from the contract's section 2 (the fields), the stop lines the gathering
 * checks read in full, and the typed command's lines (the contract's section 3, as S0.2.2 wrote them out).
 *
 * <p>How each set-up came to be: each check starts a loop of its own through the one method the plugin's start-up calls,
 * on a free loopback port, never 25580, with the wait timer at 5 seconds, and a demo told of it ({@link AiOrderChecks}'s
 * harness); a stand-in player joins that demo and types the orders a player types. Ripe wheat, where there is any, is
 * planted by the check, as the harvest checks plant it; a job set aside out of range is a stand-in errand put in hand
 * directly and set aside by a typed {@code follow}, and the owner and the body are then moved directly, each said where it
 * is done. The AI's calls go over HTTP to 127.0.0.1 from a thread of the check's own. Nothing a player built is touched.
 */
final class GameAsksChecks {
    /** The wait timer ran out with nothing for the one companion (contract, section 1). */
    private static final Map<String, Object> NOTHING_YET = Map.of("nothing_yet", true, "companion", "here");
    /** {@code /companion gather crops 2}: the started line (contract, section 3). */
    private static final String WILL_HARVEST_2 = "Ranger will harvest 2 ripe plants within 16 blocks of you. They plant each"
            + " one again. /companion follow brings them back to you and sets the job aside until /companion resume.";
    /** The count reached: the crops errand's stop line, as the harvest checks read it. */
    private static final String HARVESTED_2 = "Ranger has stopped gathering crops: they have harvested the plants you asked for."
            + " They harvested 2 plants.";
    /** No ripe crop in range: the crops errand's stop line. */
    private static final String NO_CROP = "Ranger has stopped gathering crops: there is no ripe crop within 16 blocks of you."
            + " They harvested 0 plants.";
    /** Ripe wheat, the game's top age. */
    private static final int RIPE = 7;
    /** Clock time for an errand to end in play: a walk of a few blocks and two harvests. */
    private static final long ERRAND_SECONDS = 40;

    private GameAsksChecks() {
    }

    static List<Check> all() {
        return List.of(
                new GoalFinishedWhenTheCountIsReached(),
                new GoalFinishedForAnEarlyStop(),
                new NoAiAttachedNothingRaised(),
                new JobsOutOfRangeRaiseNothing(),
                new TypedOrderDropsGoalFinished());
    }

    /** A check of this story: the companion's demo ticks while the AI plays. */
    private abstract static class GameAsksCheck extends AiOrderChecks.AiPlayCheck {
        AiOrderChecks.TypedScene owner;

        @Override
        void everyTick(int tick) {
            own.demo.tick();
        }

        /**
         * The next event: the open wait call's answer, or the answer of the wait calls made after it, each of which may run
         * out its timer with nothing yet, until {@value #ERRAND_SECONDS} seconds have passed.
         */
        @SuppressWarnings("unchecked")
        Map<String, Object> nextEvent(CompletableFuture<Map<String, Object>> open) throws Exception {
            long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(ERRAND_SECONDS);
            // Clock time: what is waited for is the endpoint's HTTP answer, whose own timer is 5 seconds.
            Map<String, Object> answer = open.get(10, TimeUnit.SECONDS);
            while (!(answer.get("event") instanceof Map<?, ?>)) {
                if (!NOTHING_YET.equals(answer) || System.nanoTime() > giveUp) {
                    throw new IllegalStateException("the wait calls answered " + answer + ", not an event");
                }
                answer = call("wait_for_event", Map.of());
            }
            return (Map<String, Object>) answer.get("event");
        }

        /** Until the companion has no errand in hand, on the main thread, or the clock time runs out. */
        void untilTheErrandHasEnded() throws Exception {
            long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(ERRAND_SECONDS);
            while (onMain(() -> owner.companion().isOnErrand())) {
                if (System.nanoTime() > giveUp) {
                    throw new IllegalStateException("the errand did not end within " + ERRAND_SECONDS + " seconds");
                }
                Thread.sleep(50);
            }
        }

        List<String> queuedKinds() throws Exception {
            return onMain(() -> own.loop().loop().queued(owner.key()).stream().map(QueuedEvent::kind).map(EventKind::wire)
                    .toList());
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
            Map<String, Object> event = nextEvent(waiting);
            expectGoalFinished(event, "count_reached", "they have harvested the plants you asked for", "They harvested 2 plants.");
            // The typed gather raised the version from 0 (contract, section 6), before the errand ended.
            expectEqual(1L, event.get("version"), "version");
            expectEqual(List.of(WILL_HARVEST_2, HARVESTED_2), heardSince(owner, heard), "lines the owner heard");
        }
    }

    private static final class GoalFinishedForAnEarlyStop extends GameAsksCheck {
        @Override
        public String id() {
            return "loop_goal_finished_early_stop_code";
        }

        @Override
        public String claim() {
            return "A gather that stops early, no ripe crop within 16 blocks, gives the waiting AI goal_finished with "
                    + "nothing_in_reach and the stop line's reason and tally";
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
            onMain(() -> owner.type("gather", "crops", "2"));
            Map<String, Object> event = nextEvent(waiting);
            expectGoalFinished(event, "nothing_in_reach", "there is no ripe crop within 16 blocks of you",
                    "They harvested 0 plants.");
            expectEqual(List.of(WILL_HARVEST_2, NO_CROP), heardSince(owner, heard), "lines the owner heard");
        }
    }

    // ---- criterion 4: no AI attached ----

    private static final class NoAiAttachedNothingRaised extends GameAsksCheck {
        @Override
        public String id() {
            return "loop_goal_finished_with_no_ai_raises_nothing";
        }

        @Override
        public String claim() {
            return "With no AI ever attached, a gather that ends with nothing waiting queues nothing and tells the owner nothing "
                    + "beyond its started and stop lines, and the first wait call gets nothing yet";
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
            untilTheErrandHasEnded();
            expectEqual(List.of(), queuedKinds(), "events queued");
            expectEqual(List.of(WILL_HARVEST_2, NO_CROP), heardSince(owner, heard), "lines the owner heard");
            Map<String, Object> first = call("wait_for_event", Map.of());
            expectEqual(NOTHING_YET, first, "the first wait call");
            expectEqual(List.of(WILL_HARVEST_2, NO_CROP), heardSince(owner, heard), "lines the owner heard after the wait");
            expectEqual(DemoCompanion.Order.FOLLOW, onMain(() -> owner.companion().order()), "order");
            seen.add("nothing queued; the owner heard the started and stop lines only; the first wait answered " + first);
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
            expectEqual(1, onMain(() -> owner.companion().waitingJobs()), "jobs waiting");
            int heard = heardCount(owner);
            onMain(() -> owner.type("gather", "crops", "2"));
            untilTheErrandHasEnded();
            Map<String, Object> next = call("wait_for_event", Map.of());
            expectEqual(NOTHING_YET, next, "the next wait call");
            expectEqual(List.of(), queuedKinds(), "events queued");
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
            untilTheErrandHasEnded();
            expectEqual(List.of("goal_finished"), queuedKinds(), "events queued once the errand ended");
            onMain(() -> owner.type("hold"));
            expectEqual(List.of(), queuedKinds(), "events queued after the typed hold");
            Map<String, Object> next = call("wait_for_event", Map.of());
            expectEqual(NOTHING_YET, next, "the AI's next wait call");
            seen.add("goal_finished queued, dropped by the typed hold; the next wait answered " + next);
        }
    }
}
