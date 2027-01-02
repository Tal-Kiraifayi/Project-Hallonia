package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.loop.LogKeeping;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Mannequin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * What the decision log keeps for the Book of Life (its design, section 3), in a real server: a death by a creeper with
 * a job in hand, and the return. The AI's endpoint is off, as in a normal start. The stand-in owner, the stand-in job
 * and the creeper, which does the damage through the game's own damage call, are put there by the check.
 */
final class CompanionBookChecks {
    private CompanionBookChecks() {
    }

    static List<Check> all() {
        return List.of(new DeathAndReturnInTheLog(), new BookTellsADeathAndAReturn(true),
                new BookTellsADeathAndAReturn(false));
    }

    /** A companion with a job in hand, killed by a creeper, then ticked as the demo does until it is back. */
    private abstract static class KilledByACreeper implements Check {
        private static final int KILL_AT = 10;
        static final String JOB = "stand-in chores";
        final List<String> wrong = new ArrayList<>();
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        AiOrderChecks.TypedScene owner;
        Location diedAt;
        private Path data;
        private Creeper creeper;
        private Mannequin dead;

        /** The companion's settings of the check's own demo. */
        CompanionSettings settings() {
            return CompanionSettings.DEFAULTS;
        }

        /** Called on each tick once it is back; an outcome ends the check. */
        abstract Outcome back(Mannequin body);

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                data = CheckRecordFolders.fresh();
                AiLoop.Started started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                        DecisionLogChecks.settings("ai-loop:\n  enabled: false\n"), data);
                DemoMode demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                        started.companions(), settings(), InstantSource.system(), CheckRecordFolders.fresh(),
                        CheckDemoRecord.DEFAULT);
                ending.onEnd(() -> {
                    demo.removeAll();
                    started.stop();
                });
                owner = AiOrderChecks.TypedScene.joined(arena, demo, StandInPlayer.NAME);
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                owner.demo.tick();
                Mannequin body = owner.companion().body();
                if (dead == null) {
                    if (tick >= KILL_AT && body != null) {
                        kill(arena, body);
                    }
                    return null;
                }
                if (creeper.isValid()) {
                    // Its first tick dead is over. A monster within 10 blocks would hold the return.
                    creeper.remove();
                }
                return body == null || body == dead || body.isDead() ? null : back(body);
            });
        }

        private void kill(Arena arena, Mannequin body) {
            owner.companion().start(new LoopChecks.Chores(JOB));
            creeper = arena.mob(Creeper.class, 0, 3);
            creeper.setAI(false);
            dead = body;
            diedAt = body.getLocation();
            body.damage(1000.0, Checks.attackBy(creeper));
            if (!body.isDead()) {
                wrong.add("the damage did not kill it");
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong + "; log " + lines());
        }

        /** This companion's lines of the kinds the book adds, in the check's own day files. */
        List<Map<String, Object>> lines() {
            return DecisionLogChecks.linesIn(data.resolve(LogKeeping.FOLDER)).stream()
                    .filter(line -> owner.key().equals(line.get("companion")))
                    .filter(line -> List.of("job_ended", "companion_died", "companion_returned", "error")
                            .contains(line.get("line")))
                    .toList();
        }

        void expectEqual(Object expected, Object found, String what) {
            if (!expected.equals(found)) {
                wrong.add(what + ": " + found + ", not " + expected);
            }
        }

        static Map<String, Object> place(Location at) {
            return Map.of("world", at.getWorld().getName(), "x", (long) at.getBlockX(), "y", (long) at.getBlockY(),
                    "z", (long) at.getBlockZ());
        }
    }

    /**
     * The loop contract, section 5: {@code companion_died} with the place, the kind of damage, the kind of who did it
     * and the job in hand, and {@code companion_returned} with the place of the new body; each once, and no
     * {@code job_ended}, as the death's line names the job.
     */
    private static final class DeathAndReturnInTheLog extends KilledByACreeper {
        @Override
        public String id() {
            return "decision_log_death_and_return";
        }

        @Override
        public String claim() {
            return "With the AI endpoint off, a companion killed by a creeper with a job in hand leaves one "
                    + "companion_died line (place, minecraft:mob_attack, minecraft:creeper, the job) and, once it is "
                    + "back, one companion_returned line with its new place";
        }

        @Override
        Outcome back(Mannequin body) {
            List<Map<String, Object>> lines = lines();
            expectEqual(List.of("companion_died", "companion_returned"),
                    lines.stream().map(line -> line.get("line")).toList(), "the lines");
            if (wrong.isEmpty()) {
                Map<String, Object> died = lines.getFirst();
                expectEqual(place(diedAt), died.get("at"), "where it died");
                expectEqual("minecraft:mob_attack", died.get("cause"), "the cause");
                expectEqual("minecraft:creeper", died.get("by"), "who did it");
                expectEqual(Map.of("name", JOB, "doing", JOB, "progress", ""), died.get("job"), "the job");
                expectEqual(place(body.getLocation()), lines.getLast().get("at"), "where it came back");
            }
            return wrong.isEmpty() ? Outcome.pass("lines: " + lines)
                    : Outcome.fail("wrong: " + wrong + "; lines: " + lines);
        }
    }

    /**
     * The owner, 2027-01-01: "Day 12: Ranger died at 120, 64, -310 by a creeper, while mining iron." and "A settings
     * switch turns places and words off." Once it is back its owner types {@code /companion book}, twice in one tick,
     * and hears their book once: the heading, the death and the return, on day 1, with the places or, with
     * {@code companion.book-shows-places-and-words} false, without them.
     */
    private static final class BookTellsADeathAndAReturn extends KilledByACreeper {
        /** Long after the answer, so that a second one would be heard. */
        private static final int LISTENS_FOR = 40;
        private final boolean places;
        private int heardBefore;
        private int ticks;
        private List<String> expected;

        BookTellsADeathAndAReturn(boolean places) {
            this.places = places;
        }

        @Override
        public String id() {
            return places ? "companion_book_tells_a_death_and_a_return" : "companion_book_with_places_off";
        }

        @Override
        public String claim() {
            return "After a death by a creeper with a job in hand and the return, /companion book, typed twice in one "
                    + "tick, tells the owner once the heading, the death and the return, oldest first, "
                    + (places ? "with their places" : "and no place, with the book's setting off");
        }

        @Override
        CompanionSettings settings() {
            return new CompanionSettings(30, 120, places);
        }

        @Override
        Outcome back(Mannequin body) {
            if (ticks++ == 0) {
                expected = List.of("Ranger's book, the newest last:",
                        "Day 1: Ranger died" + at(diedAt) + " by a creeper, while " + JOB + ".",
                        "Day 1: Ranger came back" + at(body.getLocation()) + ".");
                heardBefore = owner.player.heard().size();
                owner.type("book");
                owner.type("book");
            }
            if (ticks < LISTENS_FOR) {
                return null;
            }
            expectEqual(expected, owner.heardSince(heardBefore), "the owner heard");
            return wrong.isEmpty() ? Outcome.pass("heard: " + expected) : Outcome.fail("wrong: " + wrong);
        }

        private String at(Location at) {
            return places ? " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() : "";
        }
    }
}
