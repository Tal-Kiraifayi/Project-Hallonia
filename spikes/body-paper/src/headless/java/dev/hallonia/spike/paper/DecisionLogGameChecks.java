package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.LogKeeping;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Story S0.2.5's decision log written through the game, not from input made by hand: the lines of orders the owner
 * types, of the AI going by {@code stop} and of a companion made fresh, read back from the day's file in order
 * (criterion 1); and the events table's rows 2 and 4 written as the workload carries them out (criterion 9).
 */
final class DecisionLogGameChecks {
    private DecisionLogGameChecks() {
    }

    static List<Check> all() {
        return List.of(new TypedOrdersStopAndFresh(), new RowTwoOnceForAFarOwner(),
                new RowFourWhenTheNextErrandStarts());
    }

    /** A map of a line's fields, those named only, in the order named. */
    private static Map<String, Object> pick(Map<String, Object> line, String... names) {
        Map<String, Object> picked = new LinkedHashMap<>();
        for (String name : names) {
            picked.put(name, line.get(name));
        }
        return picked;
    }

    private static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    // ---- criterion 1, through the game ----

    /**
     * The owner, a stand-in player put there by the check, types orders through the command a player types, with
     * requests queued between them, after one wait call has attached the AI: {@code gather wood} (the default count
     * filled in), a {@code smelt} of all the pack holds (no count), and {@code come}; then the AI goes by {@code stop}
     * with a request queued, and the owner, an operator for this, makes the companion fresh. The day's file, read back
     * and parsed, holds this companion's lines in order with their fields: each typed order's {@code table_row} (row 1,
     * where the triage table weighs it) and {@code order_typed}, the request it dropped ({@code typed_order}), the
     * {@code gone} and the request it dropped ({@code ai_gone}), and the fresh companion's end and making. The loop is
     * the check's own, started as the plugin starts its own.
     */
    private static final class TypedOrdersStopAndFresh extends AiOrderChecks.AiPlayCheck {
        private static final List<String> IN_ORDER = List.of("companion_made", "attached",
                "event_made", "table_row", "order_typed", "event_dropped",
                "event_made", "table_row", "order_typed", "event_dropped",
                "event_made", "order_typed", "event_dropped",
                "event_made", "gone", "event_dropped",
                "companion_ended", "companion_made");
        private AiOrderChecks.TypedScene owner;

        @Override
        public String id() {
            return "decision_log_typed_orders_stop_and_fresh";
        }

        @Override
        public String claim() {
            return "Orders the owner types (gather wood, smelt of all, come), the AI going by stop and /companion "
                    + "fresh leave in the day's file, read back and parsed, the companion's lines in order with their "
                    + "fields: "
                    + "table_row, order_typed and the request each dropped, gone and the request it dropped, and the "
                    + "fresh companion's end and making";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            Map<String, Object> first = call("wait_for_event", Map.of());
            expectEqual(Map.of("nothing_yet", true, "companion", "here"), first, "the wait call that attaches the AI");
            onMain(() -> owner.type("ask", "one"));
            onMain(() -> owner.type("gather", "wood"));
            onMain(() -> owner.type("ask", "two"));
            onMain(() -> owner.type("smelt", "charcoal"));
            onMain(() -> owner.type("ask", "three"));
            onMain(() -> owner.type("come"));
            onMain(() -> owner.type("ask", "four"));
            expectEqual(Map.of("stopped", true), call("stop", Map.of()), "stop's answer");
            onMain(() -> {
                owner.player.asPlayer().setOp(true);
                owner.type("fresh");
            });
            List<Map<String, Object>> mine = DecisionLogChecks.linesIn(own.loop().logFile().folder()).stream()
                    .filter(line -> owner.key().equals(line.get("companion"))).toList();
            List<Object> kinds = mine.stream().map(line -> line.get("line")).toList();
            expectEqual(IN_ORDER, kinds, "this companion's lines");
            if (kinds.equals(IN_ORDER)) {
                judge(mine);
            }
            seen.add("this companion's lines: " + kinds);
        }

        private void judge(List<Map<String, Object>> lines) {
            expectEqual(List.of(0L, "ai", "owner", 1L, "owner", 0L, "owner", 1L, "owner", 0L, "owner", "owner", 0L,
                    "owner", "ai", 0L, 0L, 0L), lines.stream().map(line -> line.get("tier")).toList(), "the tiers");
            expectEqual(fields("row", "1", "decision", "start_now"), pick(lines.get(3), "row", "decision"),
                    "gather's table_row");
            expectEqual(List.of("t", "line", "companion", "tier", "word", "kind", "count", "outcome", "version"),
                    new ArrayList<>(lines.get(4).keySet()), "gather's order_typed fields");
            expectEqual(fields("word", "gather", "kind", "wood", "count", 8L, "outcome", "started", "version", 1L),
                    pick(lines.get(4), "word", "kind", "count", "outcome", "version"), "gather's order_typed");
            expectEqual(fields("event_id", lines.get(2).get("event_id"), "why", "typed_order"),
                    pick(lines.get(5), "event_id", "why"), "the request gather dropped");
            expectEqual(fields("row", "1", "decision", "start_now_shelving_job"), pick(lines.get(7), "row", "decision"),
                    "smelt's table_row");
            expectEqual(List.of("t", "line", "companion", "tier", "word", "item", "outcome", "version"),
                    new ArrayList<>(lines.get(8).keySet()), "smelt's order_typed fields, no count for all");
            expectEqual(fields("word", "smelt", "item", "charcoal", "outcome", "started", "version", 2L),
                    pick(lines.get(8), "word", "item", "outcome", "version"), "smelt's order_typed");
            expectEqual(fields("event_id", lines.get(6).get("event_id"), "why", "typed_order"),
                    pick(lines.get(9), "event_id", "why"), "the request smelt dropped");
            expectEqual(List.of("t", "line", "companion", "tier", "word", "outcome", "version"),
                    new ArrayList<>(lines.get(11).keySet()), "come's order_typed fields");
            expectEqual(fields("word", "come", "outcome", "done", "version", 3L),
                    pick(lines.get(11), "word", "outcome", "version"), "come's order_typed");
            expectEqual(fields("event_id", lines.get(10).get("event_id"), "why", "typed_order"),
                    pick(lines.get(12), "event_id", "why"), "the request come dropped");
            expectEqual("stop", lines.get(14).get("why"), "gone's why");
            expectEqual(fields("event_id", lines.get(13).get("event_id"), "why", "ai_gone"),
                    pick(lines.get(15), "event_id", "why"), "the request the AI's going dropped");
            expectEqual("fresh", lines.get(16).get("why"), "companion_ended's why");
            expectEqual("fresh", lines.get(17).get("why"), "companion_made's why");
            List<String> times = lines.stream().map(line -> (String) line.get("t")).toList();
            expectEqual(times.stream().sorted().toList(), times, "the times, never going back");
        }
    }

    // ---- criterion 9, through the workload ----

    /**
     * A stand-in errand in the middle of a unit for as long as it runs: it ends on the tick it was told to, or never.
     */
    private static final class HalfDone implements Errand {
        private final String name;
        private final Location place;
        private final int ticks;
        private int ticked;

        /** @param ticks the tick it ends on; 0 for never */
        HalfDone(String name, Location place, int ticks) {
            this.name = name;
            this.place = place;
            this.ticks = ticks;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public Optional<PartDone> partDone() {
            return Optional.of(new PartDone("the stand-in unit", "is half done", place));
        }

        /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public boolean tick(Worker worker) {
            ticked++;
            return ticks == 0 || ticked < ticks;
        }
    }

    /**
     * A stand-in companion and owner, put there by the check, the companion told of a loop of the check's own, started
     * as the plugin starts its own but with a data folder of the check's own in the system's temporary folder; each
     * tick it ticks the companion as the demo does, and after the body is there it plays the scene.
     */
    private abstract static class WorkloadScene implements Check {
        final List<String> wrong = new ArrayList<>();
        final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        LoopChecks.StandInCompanion standIn;
        AiLoop loop;
        private Path temporary;
        private int begunAt = -1;

        /** Plays the scene from the tick the body is there, counted from 0; an outcome ends it. */
        abstract Outcome scene(Arena arena, int tick);

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                try {
                    temporary = Files.createTempDirectory("hallonia-decision-log-rows");
                } catch (IOException cannot) {
                    throw new UncheckedIOException(cannot);
                }
                try {
                    startTheLoopAndTheCompanion(arena);
                } finally {
                    // Last, after a start done or failed half-way: the companion's end and the loop's stop write the
                    // log's last lines, and a line written after the folder went would make it again.
                    ending.onEnd(() -> DecisionLogChecks.deleteAll(temporary));
                }
            });
        }

        /** The clean-ups end the companion first, then stop the loop, which closes the log. */
        private void startTheLoopAndTheCompanion(Arena arena) {
            String settings = "ai-loop:\n  port: " + LoopChecks.freeLoopbackPort() + "\n  wait-seconds: 5\n";
            AiLoop.Started started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                    DecisionLogChecks.settings(settings), temporary);
            loop = started.running().orElseThrow(() -> new IllegalStateException("the check's loop did not start"));
            try {
                standIn = LoopChecks.StandInCompanion.beside(arena);
                standIn.registerWith(loop, ending);
            } finally {
                ending.onEnd(loop::stop);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                standIn.tick(arena);
                if (begunAt < 0) {
                    if (standIn.companion().presence() != Presence.HERE) {
                        return null;
                    }
                    begunAt = tick;
                }
                return scene(arena, tick - begunAt);
            });
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong);
        }

        /** This companion's table_row lines in the check's own day file, as row and decision. */
        List<String> tableRows() {
            return DecisionLogChecks.linesIn(temporary.resolve(LogKeeping.FOLDER)).stream()
                    .filter(line -> standIn.key().equals(line.get("companion")) && "table_row".equals(line.get("line")))
                    .map(line -> line.get("row") + " " + line.get("decision")).toList();
        }

        Outcome verdict(String found) {
            return wrong.isEmpty() ? Outcome.pass(found) : Outcome.fail("wrong: " + wrong + "; " + found);
        }
    }

    /**
     * Row 2 (spike E-06, section 5): an errand in the middle of a unit, put in hand through the companion's own start,
     * and the owner moved 30 blocks off. For a hundred ticks with the owner far the events table is asked as the
     * workload asks it: one row-2 line when the job is set aside, then none.
     */
    private static final class RowTwoOnceForAFarOwner extends WorkloadScene {
        private static final int FAR_FOR = 100;

        @Override
        public String id() {
            return "decision_log_row_2_once_for_a_far_owner";
        }

        @Override
        public String claim() {
            return "With a job in the middle of a unit and the owner 30 blocks off for a hundred ticks, the workload "
                    + "writes one table_row line of row 2 when it sets the job aside, and then none";
        }

        @Override
        Outcome scene(Arena arena, int tick) {
            if (tick == 0) {
                standIn.companion().start(new HalfDone("stand-in unit", standIn.owner().location(), 0));
                return null;
            }
            if (tick == 1) {
                standIn.owner().moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX + 30, 0, Arena.FACING_PLUS_X));
                return null;
            }
            if (tick < 1 + FAR_FOR) {
                return null;
            }
            List<String> rows = tableRows();
            if (!rows.equals(List.of("1 start_now", "2 set_job_aside"))) {
                wrong.add("table rows " + rows);
            }
            if (standIn.companion().workload().waiting().size() != 1) {
                wrong.add("waiting jobs " + standIn.companion().workload().waiting().size());
            }
            return verdict("table rows after " + FAR_FOR + " ticks with the owner far: " + rows);
        }
    }

    /**
     * Row 4: an errand in the middle of a unit, and a second given while it is, which waits for the unit
     * ({@code finish_unit_then_start}); the first then ends by its own tick still mid-unit, and the workload starts the
     * one waiting: one row-4 line, and the second errand in hand.
     */
    private static final class RowFourWhenTheNextErrandStarts extends WorkloadScene {
        private static final int ENDS_ON = 20;
        private HalfDone second;

        @Override
        public String id() {
            return "decision_log_row_4_when_the_next_errand_starts";
        }

        @Override
        public String claim() {
            return "When an errand ends with the next one waiting for it, the workload starts that one and writes one "
                    + "table_row line of row 4";
        }

        @Override
        Outcome scene(Arena arena, int tick) {
            if (tick == 0) {
                Location here = standIn.owner().location();
                standIn.companion().start(new HalfDone("first stand-in", here, ENDS_ON));
                second = new HalfDone("second stand-in", here, 0);
                standIn.companion().start(second);
                return null;
            }
            if (tick < ENDS_ON + 20) {
                return null;
            }
            List<String> rows = tableRows();
            if (!rows.equals(List.of("1 start_now", "1 finish_unit_then_start", "4 start_next"))) {
                wrong.add("table rows " + rows);
            }
            if (standIn.companion().workload().inHand().orElse(null) != second) {
                wrong.add("in hand " + standIn.companion().workload().inHand().map(Errand::name).orElse("nothing"));
            }
            return verdict("table rows: " + rows);
        }
    }
}
